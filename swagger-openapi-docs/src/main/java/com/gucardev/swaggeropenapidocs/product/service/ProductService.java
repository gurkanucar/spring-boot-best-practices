package com.gucardev.swaggeropenapidocs.product.service;

import com.gucardev.swaggeropenapidocs.api.Notice;
import com.gucardev.swaggeropenapidocs.api.NoticeCode;
import com.gucardev.swaggeropenapidocs.error.ApiException;
import com.gucardev.swaggeropenapidocs.error.ErrorCode;
import com.gucardev.swaggeropenapidocs.product.dto.ProductRequest;
import com.gucardev.swaggeropenapidocs.product.dto.ProductResponse;
import com.gucardev.swaggeropenapidocs.product.model.Product;
import com.gucardev.swaggeropenapidocs.product.repository.ProductRepository;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductService {

    private final ProductRepository productRepository;

    /** Below this many units a new product gets a STOCK_LOW notice. */
    static final int LOW_STOCK = 5;

    public record Slice<T>(List<T> content, long totalElements) {}

    /** The created product and, when there is something to tell, one notice (otherwise null). */
    public record Created(ProductResponse product, Notice notice) {}

    public Slice<ProductResponse> findPage(int page, int size) {
        List<Product> all = productRepository.findAll();
        int fromIndex = (int) Math.min((long) (page - 1) * size, all.size());
        int toIndex = Math.min(fromIndex + size, all.size());
        List<ProductResponse> content =
                all.subList(fromIndex, toIndex).stream().map(ProductResponse::from).toList();
        return new Slice<>(content, all.size());
    }

    public ProductResponse findById(Long id) {
        return productRepository
                .findById(id)
                .map(ProductResponse::from)
                .orElseThrow(() ->
                        new ApiException(ErrorCode.PRODUCT_NOT_FOUND, id));
    }

    public Created create(ProductRequest request) {
        productRepository.findBySku(request.sku()).ifPresent(existing -> {
            throw new ApiException(ErrorCode.SKU_TAKEN, request.sku());
        });
        Product saved = productRepository.save(Product.builder()
                .sku(request.sku())
                .name(request.name())
                .price(request.price())
                .stock(request.stock())
                .build());
        log.info("Created product id={} sku={}", saved.getId(), saved.getSku());
        Notice notice = saved.getStock() < LOW_STOCK
                ? Notice.of(NoticeCode.STOCK_LOW, "stock", saved.getStock(), saved.getSku())
                : null;
        return new Created(ProductResponse.from(saved), notice);
    }

    public List<ProductResponse> findAllSlowly() {
        long delayMillis = ThreadLocalRandom.current().nextLong(200L, 800L);
        log.info("Simulating work delayMillis={}", delayMillis);
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while simulating work", e);
        }
        return productRepository.findAll().stream().map(ProductResponse::from).toList();
    }

    public void simulateException() {
        log.warn("About to fail on purpose");
        throw new IllegalStateException("Deliberate failure to show a documented 500 response");
    }

    public void reset() {
        log.info("Resetting catalog to its seed data");
        productRepository.reset();
    }
}
