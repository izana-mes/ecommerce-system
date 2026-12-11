package com.example.shop.modules.review.controller;

import com.example.shop.common.exception.BusinessException;
import com.example.shop.common.exception.GlobalExceptionHandler;
import com.example.shop.modules.review.dto.ProductReviewDto;
import com.example.shop.modules.review.dto.ProductReviewReplyDto;
import com.example.shop.modules.review.dto.ProductReviewReplyRequestDto;
import com.example.shop.modules.review.dto.ProductReviewSummaryDto;
import com.example.shop.modules.review.service.ProductReviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductReviewControllerTest {

    private ProductReviewService productReviewService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        productReviewService = mock(ProductReviewService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ProductReviewController(productReviewService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void addReplyAcceptsContentOnlyAndReturnsServerGeneratedFields() throws Exception {
        ProductReviewReplyDto serverReply = ProductReviewReplyDto.builder()
                .id("server-uuid-1")
                .author("Jane Doe")
                .content("Thanks for your feedback!")
                .createdAt("2026-12-11T06:00:00Z")
                .build();

        ProductReviewDto review = ProductReviewDto.builder()
                .id("rev-1")
                .rating(5)
                .comment("Great!")
                .author("Alice")
                .replies(List.of(serverReply))
                .build();

        ProductReviewSummaryDto summary = ProductReviewSummaryDto.builder()
                .productID("P-500")
                .reviewCount(1)
                .averageRating(5.0)
                .reviews(List.of(review))
                .build();

        when(productReviewService.addReply(eq("P-500"), eq("rev-1"), any(ProductReviewReplyRequestDto.class), any()))
                .thenReturn(summary);

        mockMvc.perform(post("/api/products/P-500/reviews/rev-1/replies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Thanks for your feedback!\",\"id\":\"spoofed-id\",\"author\":\"Spoofed Author\",\"createdAt\":\"1999-01-01T00:00:00Z\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviews[0].replies[0].id").value("server-uuid-1"))
                .andExpect(jsonPath("$.reviews[0].replies[0].author").value("Jane Doe"))
                .andExpect(jsonPath("$.reviews[0].replies[0].content").value("Thanks for your feedback!"))
                .andExpect(jsonPath("$.reviews[0].replies[0].createdAt").value("2026-12-11T06:00:00Z"));

        ArgumentCaptor<ProductReviewReplyRequestDto> captor = ArgumentCaptor.forClass(ProductReviewReplyRequestDto.class);
        verify(productReviewService).addReply(eq("P-500"), eq("rev-1"), captor.capture(), any());
        assertThat(captor.getValue().getContent()).isEqualTo("Thanks for your feedback!");
    }

    @Test
    void addReplyRejectsNullOrBlankContentWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/products/P-500/reviews/rev-1/replies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/products/P-500/reviews/rev-1/replies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(productReviewService);
    }

    @Test
    void addReplyReturnsNotFoundWhenReviewDoesNotExist() throws Exception {
        when(productReviewService.addReply(eq("P-500"), eq("missing-rev"), any(ProductReviewReplyRequestDto.class), any()))
                .thenThrow(new BusinessException("Review not found", HttpStatus.NOT_FOUND));

        mockMvc.perform(post("/api/products/P-500/reviews/missing-rev/replies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Hello\"}"))
                .andExpect(status().isNotFound());
    }
}
