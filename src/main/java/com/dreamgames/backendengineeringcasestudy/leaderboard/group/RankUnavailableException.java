package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class RankUnavailableException extends BusinessException {

    public RankUnavailableException(ErrorCode code) {
        super(code, code.getDefaultMessage());
    }
}
