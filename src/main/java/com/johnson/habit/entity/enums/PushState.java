package com.johnson.habit.entity.enums;

public enum PushState {
    NONE,       // in the app only
    PENDING,
    SENDING,
    SENT,       // accepted by the browser's push service. We can't know whether it was seen
    FAILED
}
