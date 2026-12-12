package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class EntryRejectedException extends BusinessException {

    public EntryRejectedException(ErrorCode code) {
        super(code, code.getDefaultMessage());
    }
}
