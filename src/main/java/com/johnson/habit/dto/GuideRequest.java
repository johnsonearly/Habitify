package com.johnson.habit.dto;

import jakarta.validation.constraints.NotNull;

/** The part of the introduction someone just finished or skipped. */
public record GuideRequest(@NotNull Part done) {
    public enum Part {WELCOME, TOUR}
}
