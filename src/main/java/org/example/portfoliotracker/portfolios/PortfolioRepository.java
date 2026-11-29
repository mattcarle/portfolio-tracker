package org.example.portfoliotracker.portfolios;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PortfolioRepository extends JpaRepository<Portfolio, Long> {

    List<Portfolio> findByUserIdOrderByNameAsc(Long userId);

    Optional<Portfolio> findByIdAndUserId(Long id, Long userId);

    boolean existsByParentId(Long parentId);

    /** Same as findByIdAndUserId but takes a row lock, serialising concurrent changes to one portfolio. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Portfolio p where p.id = :id and p.userId = :userId")
    Optional<Portfolio> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);
}
