package com.shekhar.ai.studio.dto;

import java.util.List;

public record ChatModelOptionsDto(String defaultModel, List<ChatModelOptionDto> models) {
}
