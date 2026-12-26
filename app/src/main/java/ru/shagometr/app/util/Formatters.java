package ru.shagometr.app.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import ru.shagometr.app.stats.PeriodType;

/**
 * Форматирование чисел и дат для русского интерфейса.
 */
public final class Formatters {
    private static final String[] MONTHS_GENITIVE = {
            "января", "февраля", "марта", "апреля", "мая", "июня",
            "июля", "августа", "сентября", "октября", "ноября", "декабря"
    };
    private static final String[] MONTHS_NOMINATIVE = {
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    };
    private static final String[] MONTHS_SHORT = {
            "Янв", "Фев", "Мар", "Апр", "Май", "Июн",
            "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек"
    };
    private static final String[] WEEKDAYS_SHORT = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
    private static final Locale RU = Locale.forLanguageTag("ru-RU");
    private static final DateTimeFormatter TIME_HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private Formatters() {
    }

    public static String formatSteps(long steps) {
        return String.format(Locale.ROOT, "%,d", steps).replace(',', '\u00A0');
    }

    public static String oneDecimal(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "0,0";
        }
        return String.format(RU, "%.1f", value);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " Б";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(RU, "%.1f КБ", kb);
        }
        double mb = kb / 1024.0;
        return String.format(RU, "%.2f МБ", mb);
    }

    /**
     * Русское склонение: pluralRu(5, "день", "дня", "дней") -> "дней".
     */
    public static String pluralRu(long n, String one, String few, String many) {
        long mod100 = Math.abs(n) % 100;
        long mod10 = Math.abs(n) % 10;
        if (mod100 >= 11 && mod100 <= 14) {
            return many;
        }
        if (mod10 == 1) {
            return one;
        }
        if (mod10 >= 2 && mod10 <= 4) {
            return few;
        }
        return many;
    }

    public static String daysCount(int days) {
        return days + " " + pluralRu(days, "день", "дня", "дней");
    }

    public static String minutesCount(int minutes) {
        return minutes + " " + pluralRu(minutes, "минута", "минуты", "минут");
    }

    public static String intervalItem(int minutes) {
        return minutes + " " + pluralRu(minutes, "минута", "минуты", "минут");
    }

    /**
     * Компактная запись больших чисел для подписи максимума на графике.
     */
    public static String compact(long value) {
        if (value >= 1_000_000L) {
            return oneDecimal(value / 1_000_000.0) + " млн";
        }
        if (value >= 10_000L) {
            long thousands = Math.round(value / 1000.0);
            return formatSteps(thousands) + " тыс.";
        }
        return formatSteps(value);
    }

    public static String dayMonth(LocalDate date) {
        return date.getDayOfMonth() + " " + MONTHS_GENITIVE[date.getMonthValue() - 1];
    }

    public static String dayMonthYear(LocalDate date) {
        return dayMonth(date) + " " + date.getYear();
    }

    public static String monthTitle(LocalDate date) {
        return MONTHS_NOMINATIVE[date.getMonthValue() - 1] + " " + date.getYear();
    }

    public static String weekdayShort(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return WEEKDAYS_SHORT[dow.getValue() - 1];
    }

    public static String monthShort(int monthOneBased) {
        return MONTHS_SHORT[monthOneBased - 1];
    }

    public static String time(LocalTime time) {
        return TIME_HM.format(time);
    }

    public static String clockTime(long epochMs, java.time.ZoneId zone) {
        return TIME_HM.format(java.time.Instant.ofEpochMilli(epochMs).atZone(zone));
    }

    /**
     * Диапазон дат включительно, например «22–26 декабря 2026».
     */
    public static String dateRange(LocalDate from, LocalDate to) {
        if (from.equals(to)) {
            return dayMonthYear(from);
        }
        if (from.getYear() == to.getYear()) {
            if (from.getMonthValue() == to.getMonthValue()) {
                return from.getDayOfMonth() + "–" + dayMonthYear(to);
            }
            return dayMonth(from) + " – " + dayMonthYear(to);
        }
        return dayMonthYear(from) + " – " + dayMonthYear(to);
    }

    public static String periodTitle(PeriodType type, LocalDate from, LocalDate to, LocalDate today,
                                     long hourStartMs, long hourEndMs, java.time.ZoneId zone) {
        switch (type) {
            case HOUR:
                return "Последние 60 минут · " + clockTime(hourStartMs, zone) + "–" + clockTime(hourEndMs, zone);
            case THREE_HOURS:
                return "Последние 3 часа · " + clockTime(hourStartMs, zone) + "–" + clockTime(hourEndMs, zone);
            case DAY:
                return (from.equals(today) ? "Сегодня, " : "") + dayMonthYear(from);
            case WEEK:
                return dateRange(from, to);
            case MONTH:
                return monthTitle(from);
            case YEAR:
                return from.getYear() + " год";
            case CUSTOM:
            default:
                return dateRange(from, to);
        }
    }
}
