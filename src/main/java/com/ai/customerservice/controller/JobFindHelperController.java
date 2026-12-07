package com.ai.customerservice.controller;

import com.benjaminwan.ocrlibrary.OcrResult;
import io.github.mymonstercat.Model;
import io.github.mymonstercat.ocr.InferenceEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/job")
public class JobFindHelperController {

    private static final Logger log = LoggerFactory.getLogger(JobFindHelperController.class);

    /**
     * 图片本地保存目录，相对于应用运行目录
     */
    private static final Path UPLOAD_DIR = Path.of("uploads", "job");

    /**
     * OCR 引擎，首次使用时初始化（JVM 内只能使用一种推理引擎）
     */
    private volatile InferenceEngine ocrEngine;

    /**
     * 图片上传接口，文件保存在本地 uploads/job 目录下
     */
    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadImage(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "请选择要上传的图片"));
        }

        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "仅支持图片文件"));
        }

        String extension = resolveExtension(file.getOriginalFilename());
        String fileName = UUID.randomUUID().toString().replace("-", "") + extension;

        try {
            Files.createDirectories(UPLOAD_DIR);
            Path target = UPLOAD_DIR.resolve(fileName).normalize();
            file.transferTo(target.toAbsolutePath());
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "fileName", fileName,
                    "url", "/uploads/job/" + fileName
            ));
        } catch (IOException e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("success", false, "message", "图片保存失败"));
        }
    }

    /**
     * 使用本地 RapidOCR 识别图片中的文字
     */
    @PostMapping("/recognize")
    public ResponseEntity<Map<String, Object>> recognizeText(@RequestBody Map<String, String> body) {
        String fileName = body.get("fileName");
        if (fileName == null || fileName.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "缺少图片文件名"));
        }

        Path uploadDir = UPLOAD_DIR.normalize().toAbsolutePath();
        Path target = uploadDir.resolve(fileName).normalize();
        if (!target.startsWith(uploadDir) || !Files.isRegularFile(target)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "图片不存在"));
        }

        try {
            OcrResult result = getOcrEngine().runOcr(target.toString());
            String text = result.getStrRes().trim();
            if (text.isEmpty()) {
                return ResponseEntity.internalServerError()
                        .body(Map.of("success", false, "message", "未识别到文字内容"));
            }
            return ResponseEntity.ok(Map.of("success", true, "text", text));
        } catch (Exception e) {
            log.error("本地 OCR 识别失败", e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("success", false, "message", "文字识别失败：" + e.getMessage()));
        }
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
     * 从原始文件名中提取安全的扩展名，非法时返回空字符串
     */
    private String resolveExtension(String originalFilename) {
        if (originalFilename == null) {
            return "";
        }
        int dotIndex = originalFilename.lastIndexOf('.');
        if (dotIndex < 0) {
            return "";
        }
        String extension = originalFilename.substring(dotIndex).toLowerCase();
        return extension.matches("\\.[a-z0-9]{1,10}") ? extension : "";
    }
}