package com.dreamgames.backendengineeringcasestudy.tournament;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

public final class TournamentSchedule {

    public static final LocalTime START = LocalTime.MIDNIGHT;
    public static final LocalTime END = LocalTime.of(20, 0);

    private TournamentSchedule() {}

    public static LocalDate dateOf(Instant instant) {
        return LocalDate.ofInstant(instant, ZoneOffset.UTC);
    }

    public static Instant startOf(LocalDate date) {
        return date.atTime(START).toInstant(ZoneOffset.UTC);
    }

    public static Instant endOf(LocalDate date) {
        return date.atTime(END).toInstant(ZoneOffset.UTC);
    }

    public static boolean isOpen(Instant instant) {
        LocalDate date = dateOf(instant);
        return !instant.isBefore(startOf(date)) && instant.isBefore(endOf(date));
    }

    public static boolean areResultsFinal(Instant now, Instant endsAt, Duration grace) {
        return !now.isBefore(endsAt.plus(grace));
    }
}
