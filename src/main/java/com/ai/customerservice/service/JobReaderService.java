package com.ai.customerservice.service;

import java.nio.file.Path;

public interface JobReaderService {

    /**
     * 识别图片中的文字
     *
     * @param imagePath 图片文件路径
     * @return 识别出的文字
     */
    String readFromImage(Path imagePath);

    /**
     * 读取岗位页面中的文字内容
     *
     * @param pageUrl 页面 URL，仅支持包含 zhipin 或 liepin 的地址
     * @return 页面中提取出的文字
     */
    String readFromPageUrl(String pageUrl);
}