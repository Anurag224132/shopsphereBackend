package com.anurag.shopsphere.repository;

import com.anurag.shopsphere.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
}
