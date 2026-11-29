
package com.codecommitai.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(

        @NotBlank(message = "Question is required")
        @Size(max = ChatRequest.MAX_QUESTION_LENGTH, message = "Question must not exceed 4000 characters")
        String question

) {
    public static final int MAX_QUESTION_LENGTH = 4000;
}
