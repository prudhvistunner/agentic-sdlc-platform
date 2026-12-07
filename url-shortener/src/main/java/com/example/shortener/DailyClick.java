package com.example.shortener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;

// Aggregated counter only: code, day, count. No IP, user agent or other identifiers.
@Entity
@Table(name = "daily_clicks", uniqueConstraints = @UniqueConstraint(columnNames = {"code", "click_day"}))
public class DailyClick {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, length = 16)
    private String code;

    @Column(name = "click_day", nullable = false)
    private LocalDate clickDay;

    @Column(name = "click_count", nullable = false)
    private long clicks;

    protected DailyClick() {
    }

    public DailyClick(String code, LocalDate clickDay, long clicks) {
        this.code = code;
        this.clickDay = clickDay;
        this.clicks = clicks;
    }

    public String getCode() {
        return code;
    }

    public LocalDate getClickDay() {
        return clickDay;
    }

    public long getClicks() {
        return clicks;
    }
}
