package com.example.shop.modules.review.service;

import com.example.shop.common.exception.BusinessException;
import com.example.shop.modules.messaging.review.ReviewSubmittedEvent;
import com.example.shop.modules.messaging.review.ReviewSubmittedPublisher;
import com.example.shop.modules.product.entity.Product;
import com.example.shop.modules.product.repository.ProductRepository;
import com.example.shop.modules.resale.service.SellerListingCatalog;
import com.example.shop.modules.resale.entity.SellerProductListing;
import com.example.shop.modules.resale.entity.SupplierProduct;
import com.example.shop.modules.review.dto.ProductReviewDto;
import com.example.shop.modules.review.dto.ProductReviewReplyDto;
import com.example.shop.modules.review.dto.ProductReviewReplyRequestDto;
import com.example.shop.modules.review.dto.ProductReviewRequest;
import com.example.shop.modules.review.dto.ProductReviewSummaryDto;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductReviewServiceImplTest {

    private StringRedisTemplate redisTemplate;
    private ListOperations<String, String> listOperations;
    private ObjectMapper objectMapper;
    private ProductRepository productRepository;
    private ReviewSubmittedPublisher reviewSubmittedPublisher;
    private SellerListingCatalog sellerListingCatalog;
    private ProductReviewServiceImpl reviewService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        listOperations = mock(ListOperations.class);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        productRepository = mock(ProductRepository.class);
        reviewSubmittedPublisher = mock(ReviewSubmittedPublisher.class);
        sellerListingCatalog = mock(SellerListingCatalog.class);

        when(redisTemplate.opsForList()).thenReturn(listOperations);

        reviewService = new ProductReviewServiceImpl(
                redisTemplate,
                objectMapper,
                productRepository,
                reviewSubmittedPublisher,
                sellerListingCatalog
        );
        ReflectionTestUtils.setField(reviewService, "maxEntries", 200);
        ReflectionTestUtils.setField(reviewService, "ttlDays", 180L);
    }

    @Test
    void addReviewPublishesReviewSubmittedEventWithEnrichedDetails() {
        Product product = Product.builder()
                .productID("P-500")
                .productName("Wireless Headphones")
                .build();
        when(productRepository.findByProductID("P-500")).thenReturn(Optional.of(product));

        User user = User.builder()
                .email("reviewer@example.com")
                .firstName("Jane")
                .lastName("Doe")
                .build();

        ProductReviewRequest request = new ProductReviewRequest();
        request.setRating(5);
        request.setComment("Excellent sound quality!");

        reviewService.addReview("P-500", request, user);

        verify(listOperations).leftPush(eq("reviews:product:P-500"), anyString());

        ArgumentCaptor<ReviewSubmittedEvent> eventCaptor = ArgumentCaptor.forClass(ReviewSubmittedEvent.class);
        verify(reviewSubmittedPublisher).publish(eventCaptor.capture());

        ReviewSubmittedEvent event = eventCaptor.getValue();
        assertThat(event.getProductId()).isEqualTo("P-500");
        assertThat(event.getProductName()).isEqualTo("Wireless Headphones");
        assertThat(event.getRating()).isEqualTo(5);
        assertThat(event.getComment()).isEqualTo("Excellent sound quality!");
        assertThat(event.getCustomerEmail()).isEqualTo("reviewer@example.com");
    }

    @Test
    void listingReviewLookupResolvesCatalogIdWithoutQueryingGlobalProductRepository() {
        String listingId = "LISTING:d39d8642-3fc0-4882-91cc-bc9070276d34";
        when(listOperations.range(anyString(), anyLong(), anyLong())).thenReturn(List.of());

        var summary = reviewService.getReviews(listingId, 10, null);

        assertThat(summary.getProductID()).isEqualTo(listingId);
        assertThat(summary.getReviewCount()).isZero();
        verify(sellerListingCatalog).resolve(listingId);
        verify(productRepository, never()).findByProductID(listingId);
    }

    @Test
    void authenticatedReviewSubmissionKeepsSellerListingCatalogId() {
        String listingId = "LISTING:d39d8642-3fc0-4882-91cc-bc9070276d34";
        var sourceProduct = Product.builder().productName("Supplier Jacket").build();
        var offer = SupplierProduct.builder().product(sourceProduct).build();
        var listing = SellerProductListing.builder().customTitle("Cold Jacket").supplierOffer(offer).build();
        when(sellerListingCatalog.resolve(listingId)).thenReturn(listing);
        when(listOperations.range(anyString(), anyLong(), anyLong())).thenReturn(List.of());

        User user = User.builder().email("reviewer@example.com").firstName("Jane").lastName("Doe").build();
        ProductReviewRequest request = new ProductReviewRequest();
        request.setRating(5);
        request.setComment("Great jacket");

        reviewService.addReview(listingId, request, user);

        verify(listOperations).leftPush(eq("reviews:product:" + listingId), anyString());
        verify(productRepository, never()).findByProductID(listingId);
        ArgumentCaptor<ReviewSubmittedEvent> eventCaptor = ArgumentCaptor.forClass(ReviewSubmittedEvent.class);
        verify(reviewSubmittedPublisher).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getProductId()).isEqualTo(listingId);
        assertThat(eventCaptor.getValue().getProductName()).isEqualTo("Cold Jacket");
    }

    @Test
    @SuppressWarnings("unchecked")
    void addReplyGeneratesIdAuthorCreatedAtAndPersistsAndReadsFromRedis() throws Exception {
        Product product = Product.builder()
                .productID("P-500")
                .productName("Wireless Headphones")
                .active(true)
                .build();
        when(productRepository.findByProductID("P-500")).thenReturn(Optional.of(product));

        ProductReviewDto existingReview = ProductReviewDto.builder()
                .id("rev-1")
                .rating(5)
                .comment("Great product")
                .author("Alice")
                .createdAt("2026-01-01T00:00:00Z")
                .build();
        String existingJson = objectMapper.writeValueAsString(existingReview);

        List<String> storedValues = new java.util.ArrayList<>(List.of(existingJson));
        when(listOperations.range(eq("reviews:product:P-500"), anyLong(), anyLong()))
                .thenAnswer(inv -> List.copyOf(storedValues));
        doAnswer(inv -> {
            List<String> newValues = inv.getArgument(1);
            storedValues.clear();
            storedValues.addAll(newValues);
            return (long) newValues.size();
        }).when(listOperations).rightPushAll(eq("reviews:product:P-500"), anyList());

        User user = User.builder()
                .id(UUID.randomUUID())
                .email("seller@example.com")
                .firstName("Jane")
                .lastName("Doe")
                .build();

        ProductReviewReplyRequestDto request = new ProductReviewReplyRequestDto("Thank you for your review!");

        ProductReviewSummaryDto summary = reviewService.addReply("P-500", "rev-1", request, user);

        assertThat(storedValues).hasSize(1);
        ProductReviewDto persistedReview = objectMapper.readValue(storedValues.get(0), ProductReviewDto.class);
        assertThat(persistedReview.getReplies()).hasSize(1);

        ProductReviewReplyDto persistedReply = persistedReview.getReplies().get(0);
        assertThat(UUID.fromString(persistedReply.getId())).isNotNull();
        assertThat(persistedReply.getAuthor()).isEqualTo("Jane Doe");
        assertThat(persistedReply.getContent()).isEqualTo("Thank you for your review!");
        assertThat(Instant.parse(persistedReply.getCreatedAt())).isNotNull();

        assertThat(summary.getReviews()).hasSize(1);
        assertThat(summary.getReviews().get(0).getReplies()).hasSize(1);
        ProductReviewReplyDto responseReply = summary.getReviews().get(0).getReplies().get(0);
        assertThat(responseReply.getId()).isEqualTo(persistedReply.getId());
        assertThat(responseReply.getAuthor()).isEqualTo("Jane Doe");
        assertThat(responseReply.getContent()).isEqualTo("Thank you for your review!");
        assertThat(responseReply.getCreatedAt()).isEqualTo(persistedReply.getCreatedAt());
    }

    @Test
    void addReplyThrowsNotFoundWhenReviewDoesNotExist() {
        Product product = Product.builder()
                .productID("P-500")
                .productName("Wireless Headphones")
                .active(true)
                .build();
        when(productRepository.findByProductID("P-500")).thenReturn(Optional.of(product));
        when(listOperations.range(eq("reviews:product:P-500"), anyLong(), anyLong())).thenReturn(List.of());

        User user = User.builder().id(UUID.randomUUID()).email("seller@example.com").firstName("Jane").lastName("Doe").build();
        ProductReviewReplyRequestDto request = new ProductReviewReplyRequestDto("Reply text");

        assertThatThrownBy(() -> reviewService.addReply("P-500", "missing-review", request, user))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void addReplyThrowsBadRequestWhenContentIsBlank() {
        Product product = Product.builder()
                .productID("P-500")
                .productName("Wireless Headphones")
                .active(true)
                .build();
        when(productRepository.findByProductID("P-500")).thenReturn(Optional.of(product));

        User user = User.builder().id(UUID.randomUUID()).email("seller@example.com").firstName("Jane").lastName("Doe").build();

        assertThatThrownBy(() -> reviewService.addReply("P-500", "rev-1", new ProductReviewReplyRequestDto("   "), user))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> reviewService.addReply("P-500", "rev-1", null, user))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
