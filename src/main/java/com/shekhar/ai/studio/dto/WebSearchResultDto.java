package com.shekhar.ai.studio.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WebSearchResultDto {
    private String title;
    private String url;
    private String content;
    private Double score;
}
