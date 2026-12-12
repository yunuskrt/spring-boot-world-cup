package com.dreamgames.backendengineeringcasestudy.user;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class UsernameTakenException extends BusinessException {

    public UsernameTakenException() {
        super(ErrorCode.USERNAME_TAKEN, ErrorCode.USERNAME_TAKEN.getDefaultMessage());
    }
}
