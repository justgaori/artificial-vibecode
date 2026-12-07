package com.promptbench.domain;

public enum Difficulty {
    EASY("쉬움"), MEDIUM("보통"), HARD("어려움");
    private final String label;
    Difficulty(String label) { this.label = label; }
    public String getLabel() { return label; }
}
