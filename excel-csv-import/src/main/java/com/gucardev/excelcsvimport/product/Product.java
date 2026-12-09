package com.gucardev.excelcsvimport.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "product", uniqueConstraints = @UniqueConstraint(name = Product.UNIQUE_SKU, columnNames = "sku"))
public class Product {

    public static final String UNIQUE_SKU = "uk_product_sku";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Upper-case; the key an import row is matched by. */
    @Column(nullable = false, length = 40)
    private String sku;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    private LocalDate launchDate;

    @Column(nullable = false)
    private boolean active;

    @Column(length = 100)
    private String category;

    protected Product() {
    }

    public Product(String sku, String name, BigDecimal price, LocalDate launchDate, boolean active, String category) {
        this.sku = sku;
        this.name = name;
        this.price = price;
        this.launchDate = launchDate;
        this.active = active;
        this.category = category;
    }

    public void update(String name, BigDecimal price, LocalDate launchDate, boolean active, String category) {
        this.name = name;
        this.price = price;
        this.launchDate = launchDate;
        this.active = active;
        this.category = category;
    }

    public Long getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public LocalDate getLaunchDate() {
        return launchDate;
    }

    public boolean isActive() {
        return active;
    }

    public String getCategory() {
        return category;
    }
}
