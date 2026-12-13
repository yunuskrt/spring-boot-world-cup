package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class TournamentNotFoundException extends BusinessException {

    public TournamentNotFoundException() {
        super(ErrorCode.TOURNAMENT_NOT_FOUND, ErrorCode.TOURNAMENT_NOT_FOUND.getDefaultMessage());
    }
}
