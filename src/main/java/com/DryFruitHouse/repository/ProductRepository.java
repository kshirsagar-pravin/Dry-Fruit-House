package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.DryFruitHouse.entity.Product;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByProductName(String productName);

    List<Product> findByIsActiveTrue();

    List<Product> findByCategoryCategoryId(Long categoryId);

    List<Product> findByIsActiveTrueAndProductNameContainingIgnoreCase(String keyword);

    long countByCategoryCategoryId(Long categoryId);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category ORDER BY p.productId DESC")
    List<Product> findAllWithCategory();

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category c "
            + "WHERE p.isActive = true AND (c IS NULL OR c.isActive = true) "
            + "ORDER BY p.productId DESC")
    List<Product> findActiveWithCategory();

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category c "
            + "WHERE p.isActive = true AND c.categoryId = :categoryId AND c.isActive = true "
            + "ORDER BY p.productId DESC")
    List<Product> findActiveByCategoryIdWithCategory(@Param("categoryId") Long categoryId);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category c "
            + "WHERE p.isActive = true AND (c IS NULL OR c.isActive = true) "
            + "AND (LOWER(p.productName) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(COALESCE(c.categoryName, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))) "
            + "ORDER BY p.productId DESC")
    List<Product> searchActiveWithCategory(@Param("keyword") String keyword);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category c "
            + "WHERE p.isActive = true AND c.categoryId = :categoryId AND c.isActive = true "
            + "AND (LOWER(p.productName) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(COALESCE(c.categoryName, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))) "
            + "ORDER BY p.productId DESC")
    List<Product> searchActiveByCategoryWithCategory(
            @Param("categoryId") Long categoryId,
            @Param("keyword") String keyword);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category WHERE p.productId = :productId")
    Optional<Product> findByIdWithCategory(@Param("productId") Long productId);

    @Query("SELECT COUNT(ci) > 0 FROM CartItem ci WHERE ci.product.productId = :productId")
    boolean isReferencedInCarts(@Param("productId") Long productId);

    @Query("SELECT COUNT(oi) > 0 FROM OrderItem oi WHERE oi.product.productId = :productId")
    boolean isReferencedInOrders(@Param("productId") Long productId);
}
