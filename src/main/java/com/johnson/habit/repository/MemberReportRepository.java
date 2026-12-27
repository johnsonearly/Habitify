package com.johnson.habit.repository;

import com.johnson.habit.entity.MemberReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface MemberReportRepository extends JpaRepository<MemberReport, UUID> {

}
