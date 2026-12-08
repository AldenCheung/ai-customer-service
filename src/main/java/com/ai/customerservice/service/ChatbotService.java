package com.ai.customerservice.service;

public interface ChatbotService {

    /**
     * 直接调用 glm-4-flash，返回模型的原始响应
     *
     * @param message 用户消息
     * @return glm-4-flash 的原始响应 JSON
     */
    String chat(String message);
}