package com.example.shop.modules.review.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductReviewReplyRequestDto {

    @NotBlank(message = "reply content is required")
    private String content;
}
