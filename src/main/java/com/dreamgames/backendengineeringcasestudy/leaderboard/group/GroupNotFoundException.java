package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;

public class GroupNotFoundException extends BusinessException {

    public GroupNotFoundException() {
        super(ErrorCode.GROUP_NOT_FOUND, ErrorCode.GROUP_NOT_FOUND.getDefaultMessage());
    }
}
