package dev.aicompanion.entity;

import java.time.LocalDate;
import java.time.Month;

/** The New Year's Oleg. */
public final class CompanionNewYear {
    private CompanionNewYear() { }

    /** The hat is worn from 20 December to 10 January by the computer's clock. */
    public static boolean hatSeason(LocalDate day) {
        return day.getMonth() == Month.DECEMBER && day.getDayOfMonth() >= 20 || day.getMonth() == Month.JANUARY && day.getDayOfMonth() <= 10;
    }
}
