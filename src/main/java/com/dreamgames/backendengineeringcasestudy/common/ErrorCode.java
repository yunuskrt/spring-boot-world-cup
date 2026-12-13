package com.dreamgames.backendengineeringcasestudy.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "No endpoint matches this path."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This method is not supported for this path."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content type must be application/json."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "No user exists with this id."),
    TOURNAMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "No tournament exists with this id."),
    GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "No tournament group exists with this id."),
    PARTICIPATION_NOT_FOUND(HttpStatus.NOT_FOUND, "This user did not enter this tournament."),
    USERNAME_TAKEN(HttpStatus.CONFLICT, "This username is already taken."),
    TOURNAMENT_NOT_ACTIVE(HttpStatus.CONFLICT, "No tournament is running. Entry is open from 00:00 to 20:00 UTC."),
    ALREADY_ENTERED(HttpStatus.CONFLICT, "You have already entered today's tournament."),
    UNCLAIMED_REWARD(HttpStatus.CONFLICT, "Claim your last tournament's result before entering a new one."),
    GROUP_NOT_STARTED(HttpStatus.CONFLICT, "This group has not started, so it has no ranks."),
    TOURNAMENT_NOT_ENDED(HttpStatus.CONFLICT, "This tournament's results are not final yet."),
    NO_REWARD_TO_CLAIM(HttpStatus.CONFLICT, "Your last tournament has no reward to claim."),
    REWARD_ALREADY_CLAIMED(HttpStatus.CONFLICT, "You have already claimed this reward."),
    LEVEL_TOO_LOW(HttpStatus.UNPROCESSABLE_CONTENT, "Entering a tournament requires level 20."),
    INSUFFICIENT_COINS(HttpStatus.UNPROCESSABLE_CONTENT, "Entering a tournament costs 1000 coins."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
