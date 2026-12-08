package com.ai.customerservice.service.impl;

import com.ai.customerservice.service.JobReaderService;
import com.benjaminwan.ocrlibrary.OcrResult;
import io.github.mymonstercat.Model;
import io.github.mymonstercat.ocr.InferenceEngine;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class JobReaderServiceImpl implements JobReaderService {

    private static final String UNSUPPORTED_SITE_MESSAGE = "仅支持Boss直聘和猎聘岗位";

    /**
     * 不参与正文提取的标签内容
     */
    private static final Pattern IGNORED_BLOCK =
            Pattern.compile("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>");

    /**
     * 块级标签边界，替换为换行以保留段落结构
     */
    private static final Pattern BLOCK_BOUNDARY =
            Pattern.compile("(?i)</?(br|p|div|li|ul|ol|tr|td|th|h[1-6]|section|article|header|footer)[^>]*>");

    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * OCR 引擎，首次使用时初始化（JVM 内只能使用一种推理引擎）
     */
    private volatile InferenceEngine ocrEngine;

    @Override
    public String readFromImage(Path imagePath) {
        OcrResult result = getOcrEngine().runOcr(imagePath.toString());
        return result.getStrRes().trim();
    }

    @Override
    public String readFromPageUrl(String pageUrl) {
        URI uri = validatePageUrl(pageUrl);
        String html = fetchPage(uri);
        return extractText(html);
    }

    private InferenceEngine getOcrEngine() {
        if (ocrEngine == null) {
            synchronized (this) {
                if (ocrEngine == null) {
                    ocrEngine = InferenceEngine.getInstance(Model.ONNX_PPOCR_V4);
                }
            }
        }
        return ocrEngine;
    }

    /**
     * 校验入参必须是合法的页面 URL，且域名包含 zhipin 或 liepin
     */
    private URI validatePageUrl(String pageUrl) {
        if (pageUrl == null || pageUrl.isBlank()) {
            throw new IllegalArgumentException(UNSUPPORTED_SITE_MESSAGE);
        }

        URI uri;
        try {
            uri = URI.create(pageUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(UNSUPPORTED_SITE_MESSAGE);
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException(UNSUPPORTED_SITE_MESSAGE);
        }

        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (!lowerHost.contains("zhipin") && !lowerHost.contains("liepin")) {
            throw new IllegalArgumentException(UNSUPPORTED_SITE_MESSAGE);
        }
        return uri;
    }

    /**
     * 请求页面并返回 HTML 内容
     */
    private String fetchPage(URI uri) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("页面读取失败，状态码：" + response.statusCode());
            }
            return response.body();
        } catch (IOException e) {
            throw new IllegalStateException("页面读取失败：" + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("页面读取被中断", e);
        }
    }

    /**
     * 从 HTML 中提取纯文字内容
     */
    private String extractText(String html) {
        String content = IGNORED_BLOCK.matcher(html).replaceAll(" ");
        content = BLOCK_BOUNDARY.matcher(content).replaceAll("\n");
        content = TAG.matcher(content).replaceAll(" ");
        content = decodeEntities(content);
        content = content.replace('\u00A0', ' ');
        content = content.replaceAll("[\\t\\x0B\\f\\r]+", " ");
        content = content.replaceAll(" *\\n *", "\n");
        content = content.replaceAll(" {2,}", " ");
        content = content.replaceAll("\\n{2,}", "\n");
        return content.trim();
    }

    /**
     * 解码常用的 HTML 实体
     */
    private String decodeEntities(String text) {
        return text.replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }
}