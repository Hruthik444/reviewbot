package com.reviewbot.repository;

import com.reviewbot.entities.ReviewJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReviewJobRepository extends JpaRepository<ReviewJob, Long> {

    Optional<ReviewJob> findByDeliveryId(String deliveryId);

    boolean existsByDeliveryId(String deliveryId);
}