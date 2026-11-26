package com.offerpilot.common.utils;

public interface AiUsageRecorder {
    void record(int tokens);

    default void recordUserByokUsage(int tokens) {}

    default void checkBeforeCall() {}

    default Double getTemperature() {
        return 0.7;
    }
}
