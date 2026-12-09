package com.gucardev.excelcsvimport.product;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** To see what an import did. */
@RestController
class ProductController {

    private final ProductRepository products;

    ProductController(ProductRepository products) {
        this.products = products;
    }

    record ProductView(String sku, String name, BigDecimal price, LocalDate launchDate, boolean active,
                       String category) {
    }

    /** By SKU; {@code page} from 0, {@code size} 1-100. */
    @GetMapping("/api/products")
    List<ProductView> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        PageRequest request = PageRequest.of(Math.clamp(page, 0, 100_000), Math.clamp(size, 1, 100), Sort.by("sku"));
        return products.findAll(request).map(p -> new ProductView(p.getSku(), p.getName(), p.getPrice(),
                p.getLaunchDate(), p.isActive(), p.getCategory())).getContent();
    }
}
