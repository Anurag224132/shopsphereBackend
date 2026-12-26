package com.anurag.shopsphere.repository;

import com.anurag.shopsphere.entity.ReturnRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, UUID> {
}
