package com.jassist.settings;

/**
 * setter 生成风格。
 */
public enum SetterStyle {
    /**
     * void setName(String name)
     */
    STANDARD("标准（void setXxx）"),
    /**
     * User setName(String name) { ... return this; }
     */
    CHAINED("链式（Xxx setXxx，返回 this）"),
    /**
     * User name(String name) { ... return this; }
     */
    FLUENT("Fluent（Xxx xxx，返回 this）");

    private final String displayName;

    SetterStyle(@org.jetbrains.annotations.NotNull String displayName) {
        this.displayName = displayName;
    }

    public @org.jetbrains.annotations.NotNull String getDisplayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
