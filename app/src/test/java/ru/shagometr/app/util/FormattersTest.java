package ru.shagometr.app.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import ru.shagometr.app.stats.PeriodType;

public class FormattersTest {
    @Test
    public void formatsStepsWithGrouping() {
        assertEquals("12\u00A0345", Formatters.formatSteps(12345));
        assertEquals("0", Formatters.formatSteps(0));
    }

    @Test
    public void russianPlurals() {
        assertEquals("день", Formatters.pluralRu(1, "день", "дня", "дней"));
        assertEquals("дня", Formatters.pluralRu(2, "день", "дня", "дней"));
        assertEquals("дней", Formatters.pluralRu(5, "день", "дня", "дней"));
        assertEquals("дней", Formatters.pluralRu(11, "день", "дня", "дней"));
        assertEquals("дней", Formatters.pluralRu(14, "день", "дня", "дней"));
        assertEquals("дня", Formatters.pluralRu(22, "день", "дня", "дней"));
        assertEquals("день", Formatters.pluralRu(101, "день", "дня", "дней"));
        assertEquals("90 дней", Formatters.daysCount(90));
        assertEquals("1 минута", Formatters.intervalItem(1));
        assertEquals("2 минуты", Formatters.intervalItem(2));
        assertEquals("5 минут", Formatters.intervalItem(5));
        assertEquals("21 минута", Formatters.intervalItem(21));
    }

    @Test
    public void dateRanges() {
        LocalDate from = LocalDate.of(2026, 12, 22);
        LocalDate to = LocalDate.of(2026, 12, 26);
        assertEquals("22–26 декабря 2026", Formatters.dateRange(from, to));
        assertEquals("20 ноября – 5 декабря 2026",
                Formatters.dateRange(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 5)));
        assertEquals("29 декабря 2025 – 4 января 2026",
                Formatters.dateRange(LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 4)));
        assertEquals("26 декабря 2026", Formatters.dayMonthYear(to));
        assertEquals("Декабрь 2026", Formatters.monthTitle(to));
        assertEquals("Сб", Formatters.weekdayShort(to));
    }

    @Test
    public void periodTitles() {
        ZoneId zone = ZoneOffset.ofHours(3);
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 26, 13, 5, 30, 0, zone);
        long end = now.toInstant().toEpochMilli();
        long start = end - 3_600_000L;
        assertEquals("Последние 60 минут · 12:05–13:05",
                Formatters.periodTitle(PeriodType.HOUR, now.toLocalDate(), now.toLocalDate(),
                        now.toLocalDate(), start, end, zone));
        assertEquals("Последние 3 часа · 10:05–13:05",
                Formatters.periodTitle(PeriodType.THREE_HOURS, now.toLocalDate(), now.toLocalDate(),
                        now.toLocalDate(), end - 3 * 3_600_000L, end, zone));
        assertEquals("Сегодня, 26 декабря 2026",
                Formatters.periodTitle(PeriodType.DAY, now.toLocalDate(), now.toLocalDate(),
                        now.toLocalDate(), start, end, zone));
        assertEquals("Декабрь 2026",
                Formatters.periodTitle(PeriodType.MONTH, LocalDate.of(2026, 12, 1), now.toLocalDate(),
                        now.toLocalDate(), start, end, zone));
        assertEquals("2026 год",
                Formatters.periodTitle(PeriodType.YEAR, LocalDate.of(2026, 1, 1), now.toLocalDate(),
                        now.toLocalDate(), start, end, zone));
    }

    @Test
    public void bytesAndDecimals() {
        assertEquals("512 Б", Formatters.formatBytes(512));
        assertEquals("1,0 КБ", Formatters.formatBytes(1024));
        assertEquals("1,00 МБ", Formatters.formatBytes(1024 * 1024));
        assertEquals("54,3", Formatters.oneDecimal(54.321));
        assertEquals("0,0", Formatters.oneDecimal(Double.NaN));
        assertEquals("12 тыс.", Formatters.compact(12_345));
        assertEquals("1,5 млн", Formatters.compact(1_500_000));
    }
}
