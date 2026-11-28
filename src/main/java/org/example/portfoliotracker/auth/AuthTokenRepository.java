package org.example.portfoliotracker.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {

    @Query("select t from AuthToken t join fetch t.user where t.tokenHash = :hash and t.type = :type")
    Optional<AuthToken> findByHashAndType(@Param("hash") String hash, @Param("type") TokenType type);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from AuthToken t where t.user.id = :userId and t.type = :type and t.usedAt is null")
    void deleteUnused(@Param("userId") Long userId, @Param("type") TokenType type);
}
