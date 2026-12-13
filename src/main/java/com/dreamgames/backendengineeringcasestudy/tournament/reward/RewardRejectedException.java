package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class RewardRejectedException extends BusinessException {

    public RewardRejectedException(ErrorCode code) {
        super(code, code.getDefaultMessage());
    }
}
