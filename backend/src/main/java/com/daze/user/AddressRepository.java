package com.daze.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AddressRepository extends JpaRepository<Address, UUID> {

    List<Address> findByUserIdOrderByIsDefaultDescCreatedAtAsc(UUID userId);

    Optional<Address> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    @Modifying
    @Query("update Address a set a.isDefault = false where a.userId = :userId and a.id <> :keep")
    void clearOtherDefaults(UUID userId, UUID keep);

    @Modifying
    @Query("delete from Address a where a.userId = :userId")
    void deleteAllForUser(UUID userId);
}
