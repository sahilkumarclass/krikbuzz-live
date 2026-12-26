package com.sahilkumar.krikbuzz.ai.ask;

/** @param overRef CURRENT or PREVIOUS when the question refers to an over relative to now */
public record ToolCall(MatchTool tool, String player, Integer over, OverRef overRef, Integer count, Integer innings) {

    public enum OverRef { CURRENT, PREVIOUS }

    public static ToolCall of(MatchTool tool) {
        return new ToolCall(tool, null, null, null, null, null);
    }

    public static final ToolCall UNSUPPORTED = of(MatchTool.UNSUPPORTED);
}
