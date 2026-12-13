package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import com.dreamgames.backendengineeringcasestudy.tournament.TournamentNotFoundException;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CountryLeaderboardService {

    private final TournamentRepository tournamentRepository;
    private final CountryScoreRepository countryScoreRepository;

    public CountryLeaderboardService(
            TournamentRepository tournamentRepository, CountryScoreRepository countryScoreRepository) {
        this.tournamentRepository = tournamentRepository;
        this.countryScoreRepository = countryScoreRepository;
    }

    @Transactional(readOnly = true)
    public CountryLeaderboardResponse leaderboardOf(long tournamentId) {
        if (!tournamentRepository.existsById(tournamentId)) {
            throw new TournamentNotFoundException();
        }
        return new CountryLeaderboardResponse(
                tournamentId, CountryRanking.of(countryScoreRepository.findTotals(tournamentId)));
    }
}
