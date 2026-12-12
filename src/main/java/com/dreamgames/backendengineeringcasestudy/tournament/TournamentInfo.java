package com.dreamgames.backendengineeringcasestudy.tournament;

import java.time.Instant;
import java.time.LocalDate;

public record TournamentInfo(long id, LocalDate date, Instant startsAt, Instant endsAt) {

    public static TournamentInfo from(Tournament tournament) {
        return new TournamentInfo(
                tournament.getId(), tournament.getDate(), tournament.getStartsAt(), tournament.getEndsAt());
    }
}
