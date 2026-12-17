package com.jassist.settings;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

/**
 * 项目级 Jassist 配置，保存在 .idea/jassist.xml。
 */
@Service(Service.Level.PROJECT)
@State(name = "JassistSettings", storages = @Storage("jassist.xml"))
public final class JassistSettings implements PersistentStateComponent<JassistSettings.State> {

    public static final String DEFAULT_LOGGER_TYPE = "org.slf4j.Logger";

    public static final class State {
        /**
         * 是否为生成的代码添加 @Generated 注解，并使用注解识别生成代码。
         */
        public boolean addGeneratedAnnotation = true;

        /**
         * 日志变量是否为 static。
         */
        public boolean staticLogger = true;

        /**
         * 日志类型全限定名，默认 SLF4J。
         */
        public String loggerType = DEFAULT_LOGGER_TYPE;

        /**
         * 自定义日志变量名；为空时使用 LOG / log。
         */
        public String loggerVariableName = "";

        /**
         * 构造器是否为 @NonNull 字段生成空值检查。
         */
        public boolean constructorNullCheck = true;

        /**
         * setter 生成风格：STANDARD / CHAINED / FLUENT。
         */
        public String setterStyle = "STANDARD";

        /**
         * Builder 是否生成 toBuilder()。
         */
        public boolean builderToBuilder = true;
    }

    private State state = new State();

    public static JassistSettings getInstance(@NotNull Project project) {
        return project.getService(JassistSettings.class);
    }

    public boolean isAddGeneratedAnnotation() {
        return state.addGeneratedAnnotation;
    }

    public void setAddGeneratedAnnotation(boolean value) {
        state.addGeneratedAnnotation = value;
    }

    public boolean isStaticLogger() {
        return state.staticLogger;
    }

    public void setStaticLogger(boolean value) {
        state.staticLogger = value;
    }

    public @NotNull String getLoggerType() {
        return state.loggerType == null || state.loggerType.isBlank()
                ? DEFAULT_LOGGER_TYPE
                : state.loggerType;
    }

    public void setLoggerType(@NotNull String value) {
        state.loggerType = value;
    }

    public @NotNull String getLoggerVariableName() {
        return state.loggerVariableName == null ? "" : state.loggerVariableName;
    }

    public void setLoggerVariableName(@NotNull String value) {
        state.loggerVariableName = value;
    }

    public boolean isConstructorNullCheck() {
        return state.constructorNullCheck;
    }

    public void setConstructorNullCheck(boolean value) {
        state.constructorNullCheck = value;
    }

    public @NotNull SetterStyle getSetterStyle() {
        if (state.setterStyle == null) {
            return SetterStyle.STANDARD;
        }
        try {
            return SetterStyle.valueOf(state.setterStyle);
        } catch (IllegalArgumentException e) {
            return SetterStyle.STANDARD;
        }
    }

    public void setSetterStyle(@NotNull SetterStyle style) {
        state.setterStyle = style.name();
    }

    public boolean isBuilderToBuilder() {
        return state.builderToBuilder;
    }

    public void setBuilderToBuilder(boolean value) {
        state.builderToBuilder = value;
    }

    @Override
    public @NotNull State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
    }
}
