package com.example.shortener;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ClickRepository extends JpaRepository<DailyClick, Long> {

    List<DailyClick> findByCodeOrderByClickDay(String code);

    @Transactional
    @Modifying
    @Query("update DailyClick d set d.clicks = d.clicks + :n where d.code = :code and d.clickDay = :day")
    int increment(@Param("code") String code, @Param("day") LocalDate day, @Param("n") long n);

    @Transactional
    long deleteByCode(String code);

    @Transactional
    @Modifying
    @Query("delete from DailyClick d where d.clickDay < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDate cutoff);
}
