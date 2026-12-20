package com.pocketwise.category.repository;

import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    /** System defaults plus the user's own categories (archived included, so history still resolves). */
    @Query("""
            select c from Category c
            where c.ownerUserId is null or c.ownerUserId = :userId
            order by c.kind, case when c.ownerUserId is null then 0 else 1 end, c.sortOrder, lower(c.name)
            """)
    List<Category> findVisible(@Param("userId") UUID userId);

    @Query("select c from Category c where c.id = :id and (c.ownerUserId is null or c.ownerUserId = :userId)")
    Optional<Category> findVisible(@Param("id") UUID id, @Param("userId") UUID userId);

    Optional<Category> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    @Query("""
            select count(c) > 0 from Category c
            where c.ownerUserId = :userId and c.kind = :kind and lower(c.name) = lower(:name)
              and c.archivedAt is null and (:excludeId is null or c.id <> :excludeId)
            """)
    boolean existsActiveName(@Param("userId") UUID userId, @Param("kind") CategoryKind kind,
            @Param("name") String name, @Param("excludeId") UUID excludeId);
}
