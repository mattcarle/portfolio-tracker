package com.carle7.portfoliotracker.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    @Query("select u from AppUser u where lower(u.username) = lower(:username)")
    Optional<AppUser> findByUsername(@Param("username") String username);

    /** The reference currencies users have chosen, without repeats. */
    @Query("select distinct u.referenceCurrency from AppUser u")
    List<String> findReferenceCurrencies();

    Optional<AppUser> findByExternalId(String externalId);

    @Query("select u from AppUser u where lower(u.email) = lower(:email)")
    Optional<AppUser> findByEmail(@Param("email") String email);
}
