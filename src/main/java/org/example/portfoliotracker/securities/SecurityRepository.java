package org.example.portfoliotracker.securities;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SecurityRepository extends JpaRepository<Security, Long> {

    @EntityGraph(attributePaths = "identifiers")
    List<Security> findAllByOrderByNameAsc();

    @EntityGraph(attributePaths = "identifiers")
    Optional<Security> findWithIdentifiersById(Long id);

    @EntityGraph(attributePaths = "identifiers")
    List<Security> findWithIdentifiersByIdIn(Collection<Long> ids);

    /** Existing identifiers with any of the given values (callers then match on type too). */
    @Query("select new org.example.portfoliotracker.securities.IdentifierMatch(i.security.id, i.type, i.value) "
            + "from Identifier i where i.value in :values")
    List<IdentifierMatch> findIdentifierMatches(@Param("values") Collection<String> values);
}
