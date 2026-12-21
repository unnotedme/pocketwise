package com.pocketwise.household.repository;

import com.pocketwise.household.entity.Household;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdRepository extends JpaRepository<Household, UUID> {}
