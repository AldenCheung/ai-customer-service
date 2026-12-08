package com.ai.customerservice.service.impl;

import com.ai.customerservice.service.ChatbotService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Service
public class ChatbotServiceImpl implements ChatbotService {

    private static final String ZHIPU_CHAT_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions";
    private static final String CHATBOT_MODEL = "glm-4-flash";

    private final RestClient restClient = RestClient.create();

    @Value("${langchain4j.zhipu-ai.api-key}")
    private String zhipuApiKey;

    @Override
    public String chat(String message) {
        Map<String, Object> payload = Map.of(
                "model", CHATBOT_MODEL,
                "messages", List.of(Map.of("role", "user", "content", message))
        );

        return restClient.post()
                .uri(ZHIPU_CHAT_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + zhipuApiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);
    }
}