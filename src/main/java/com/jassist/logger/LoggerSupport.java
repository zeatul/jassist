package com.jassist.logger;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnonymousClass;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiMember;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiType;
import com.intellij.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 日志变量生成支持。
 */
public final class LoggerSupport {

    public static final String DEFAULT_VARIABLE_STATIC = "LOG";
    public static final String DEFAULT_VARIABLE_INSTANCE = "log";

    private LoggerSupport() {
    }

    public enum Argument {
        CLASS,
        CLASS_NAME,
        NONE
    }

    public enum BuiltInType {
        SLF4J("SLF4J", "org.slf4j.Logger", "org.slf4j.LoggerFactory", "getLogger", Argument.CLASS),
        LOG4J2("Log4j2", "org.apache.logging.log4j.Logger",
                "org.apache.logging.log4j.LogManager", "getLogger", Argument.CLASS),
        LOG4J("Log4j 1.x", "org.apache.log4j.Logger", "org.apache.log4j.Logger",
                "getLogger", Argument.CLASS),
        COMMONS_LOGGING("Commons Logging", "org.apache.commons.logging.Log",
                "org.apache.commons.logging.LogFactory", "getLog", Argument.CLASS),
        JUL("java.util.logging", "java.util.logging.Logger", "java.util.logging.Logger",
                "getLogger", Argument.CLASS_NAME),
        JBOSS_LOGGING("JBoss Logging", "org.jboss.logging.Logger",
                "org.jboss.logging.Logger", "getLogger", Argument.CLASS);

        private final String displayName;
        private final String typeFqn;
        private final String factoryFqn;
        private final String factoryMethod;
        private final Argument argument;

        BuiltInType(@NotNull String displayName, @NotNull String typeFqn, @NotNull String factoryFqn,
                    @NotNull String factoryMethod, @NotNull Argument argument) {
            this.displayName = displayName;
            this.typeFqn = typeFqn;
            this.factoryFqn = factoryFqn;
            this.factoryMethod = factoryMethod;
            this.argument = argument;
        }

        public @NotNull String getDisplayName() {
            return displayName;
        }

        public @NotNull String getTypeFqn() {
            return typeFqn;
        }

        public boolean isAvailable(@NotNull Project project) {
            return findClass(project, typeFqn) != null && findClass(project, factoryFqn) != null;
        }

        private @NotNull LoggerSpec spec() {
            return new LoggerSpec(displayName, typeFqn, factoryFqn, factoryMethod, argument, false);
        }
    }

    /**
     * 实际生成日志字段所需的信息。
     */
    public static final class LoggerSpec {
        private final String displayName;
        private final String typeFqn;
        private final String factoryFqn;
        private final String factoryMethod;
        private final Argument argument;
        private final boolean constructor;

        private LoggerSpec(@NotNull String displayName, @NotNull String typeFqn,
                           @Nullable String factoryFqn, @Nullable String factoryMethod,
                           @NotNull Argument argument, boolean constructor) {
            this.displayName = displayName;
            this.typeFqn = typeFqn;
            this.factoryFqn = factoryFqn;
            this.factoryMethod = factoryMethod;
            this.argument = argument;
            this.constructor = constructor;
        }

        public @NotNull String getDisplayName() {
            return displayName;
        }

        public @NotNull String getTypeFqn() {
            return typeFqn;
        }

        public @Nullable String getFactoryFqn() {
            return factoryFqn;
        }

        public @Nullable String getFactoryMethod() {
            return factoryMethod;
        }

        public @NotNull Argument getArgument() {
            return argument;
        }

        public boolean isConstructor() {
            return constructor;
        }
    }

    public static boolean isSupportedClass(@Nullable PsiClass psiClass) {
        return psiClass != null
                && psiClass.getName() != null
                && !psiClass.isInterface()
                && !psiClass.isEnum()
                && !psiClass.isAnnotationType()
                && !psiClass.isRecord()
                && !(psiClass instanceof PsiAnonymousClass);
    }

    /**
     * 当前项目是否至少有一种可用的日志类型。
     */
    public static boolean hasAvailableLogger(@NotNull Project project) {
        return resolveEffective(project, JassistSettings.getInstance(project).getLoggerType()) != null;
    }

    /**
     * 配置中选择的类型优先；不可用时按内置优先级回退。
     */
    @Nullable
    public static LoggerSpec resolveEffective(@NotNull Project project, @Nullable String selectedType) {
        LoggerSpec selected = resolve(project, selectedType);
        if (selected != null) {
            return selected;
        }
        for (BuiltInType type : BuiltInType.values()) {
            if (type.isAvailable(project)) {
                return type.spec();
            }
        }
        return null;
    }

    @Nullable
    public static LoggerSpec resolve(@NotNull Project project, @Nullable String typeFqn) {
        if (typeFqn == null || typeFqn.isBlank()) {
            return null;
        }
        for (BuiltInType type : BuiltInType.values()) {
            if (type.getTypeFqn().equals(typeFqn)) {
                return type.isAvailable(project) ? type.spec() : null;
            }
        }
        return resolveCustom(project, typeFqn);
    }

    public static boolean isAvailable(@NotNull Project project, @NotNull String typeFqn) {
        return resolve(project, typeFqn) != null;
    }

    public static @NotNull List<BuiltInType> getAvailableBuiltInTypes(@NotNull Project project) {
        List<BuiltInType> result = new ArrayList<>();
        for (BuiltInType type : BuiltInType.values()) {
            if (type.isAvailable(project)) {
                result.add(type);
            }
        }
        return result;
    }

    @Nullable
    private static LoggerSpec resolveCustom(@NotNull Project project, @NotNull String typeFqn) {
        PsiClass type = findClass(project, typeFqn);
        if (type == null || type.getQualifiedName() == null) {
            return null;
        }
        for (String methodName : new String[]{"getLogger", "getLog", "logger"}) {
            for (PsiMethod method : type.findMethodsByName(methodName, true)) {
                if (!method.hasModifierProperty(PsiModifier.STATIC)) {
                    continue;
                }
                PsiParameter[] parameters = method.getParameterList().getParameters();
                if (parameters.length == 0) {
                    return new LoggerSpec(typeFqn, typeFqn, type.getQualifiedName(), methodName,
                            Argument.NONE, false);
                }
                if (parameters.length != 1) {
                    continue;
                }
                PsiType parameterType = parameters[0].getType();
                if (isClassType(parameterType)) {
                    return new LoggerSpec(typeFqn, typeFqn, type.getQualifiedName(), methodName,
                            Argument.CLASS, false);
                }
                if (isStringType(parameterType)) {
                    return new LoggerSpec(typeFqn, typeFqn, type.getQualifiedName(), methodName,
                            Argument.CLASS_NAME, false);
                }
            }
        }

        if (type.isInterface() || type.hasModifierProperty(PsiModifier.ABSTRACT)) {
            return null;
        }
        PsiMethod[] constructors = type.getConstructors();
        if (constructors.length == 0) {
            return new LoggerSpec(typeFqn, typeFqn, null, null, Argument.NONE, true);
        }
        for (PsiMethod constructor : constructors) {
            if (constructor.getParameterList().getParametersCount() == 0
                    && !constructor.hasModifierProperty(PsiModifier.PRIVATE)) {
                return new LoggerSpec(typeFqn, typeFqn, null, null, Argument.NONE, true);
            }
        }
        return null;
    }

    private static boolean isClassType(@NotNull PsiType type) {
        PsiClass resolved = resolveClass(type);
        if (resolved != null) {
            return "java.lang.Class".equals(resolved.getQualifiedName());
        }
        String text = type.getCanonicalText();
        return "java.lang.Class".equals(text)
                || text.startsWith("java.lang.Class<")
                || "Class".equals(text)
                || text.startsWith("Class<");
    }

    private static boolean isStringType(@NotNull PsiType type) {
        PsiClass resolved = resolveClass(type);
        if (resolved != null) {
            return "java.lang.String".equals(resolved.getQualifiedName());
        }
        String text = type.getCanonicalText();
        return "java.lang.String".equals(text) || "String".equals(text);
    }

    @Nullable
    private static PsiClass resolveClass(@NotNull PsiType type) {
        return type instanceof com.intellij.psi.PsiClassType
                ? ((com.intellij.psi.PsiClassType) type).resolve()
                : null;
    }

    /**
     * @return true 表示已生成；字段重名或没有可用类型时返回 false
     */
    public static boolean addLogger(@NotNull Project project, @NotNull PsiClass psiClass) {
        JassistSettings settings = JassistSettings.getInstance(project);
        LoggerSpec spec = resolveEffective(project, settings.getLoggerType());
        if (spec == null || !isSupportedClass(psiClass)) {
            return false;
        }

        String variableName = effectiveVariableName(settings);
        if (psiClass.findFieldByName(variableName, false) != null) {
            return false;
        }

        String fieldText = buildFieldText(psiClass, spec, variableName, settings.isStaticLogger());
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        WriteCommandAction.runWriteCommandAction(
                project,
                "jassist: 添加日志变量",
                null,
                () -> {
                    PsiField field = factory.createFieldFromText(fieldText, psiClass);
                    PsiElement firstMember = null;
                    for (PsiElement child : psiClass.getChildren()) {
                        if (child instanceof PsiMember) {
                            firstMember = child;
                            break;
                        }
                    }
                    PsiElement added = firstMember == null
                            ? psiClass.add(field)
                            : psiClass.addBefore(field, firstMember);
                    if (added instanceof PsiField) {
                        PsiField addedField = (PsiField) added;
                        JavaCodeStyleManager.getInstance(project).shortenClassReferences(addedField);
                        GeneratedCodeSupport.markGenerated(project, addedField, addedField);
                        com.intellij.psi.codeStyle.CodeStyleManager.getInstance(project)
                                .reformat(addedField);
                    }
                },
                psiClass.getContainingFile()
        );
        return true;
    }

    public static @NotNull String effectiveVariableName(@NotNull JassistSettings settings) {
        String custom = settings.getLoggerVariableName();
        if (custom != null) {
            String trimmed = custom.trim();
            if (isValidJavaIdentifier(trimmed)) {
                return trimmed;
            }
        }
        return settings.isStaticLogger() ? DEFAULT_VARIABLE_STATIC : DEFAULT_VARIABLE_INSTANCE;
    }

    public static @NotNull String defaultVariableName(boolean staticLogger) {
        return staticLogger ? DEFAULT_VARIABLE_STATIC : DEFAULT_VARIABLE_INSTANCE;
    }

    private static boolean isValidJavaIdentifier(@NotNull String value) {
        if (value.isEmpty() || !Character.isJavaIdentifierStart(value.charAt(0))) {
            return false;
        }
        for (int i = 1; i < value.length(); i++) {
            if (!Character.isJavaIdentifierPart(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static @NotNull String buildFieldText(@NotNull PsiClass psiClass, @NotNull LoggerSpec spec,
                                                  @NotNull String variableName, boolean staticLogger) {
        String className = psiClass.getName();
        String modifiers = "private " + (staticLogger ? "static " : "") + "final ";
        String initializer;
        if (spec.isConstructor()) {
            initializer = "new " + spec.getTypeFqn() + "()";
        } else {
            String argument;
            switch (spec.getArgument()) {
                case CLASS:
                    argument = className + ".class";
                    break;
                case CLASS_NAME:
                    argument = className + ".class.getName()";
                    break;
                default:
                    argument = "";
                    break;
            }
            initializer = spec.getFactoryFqn() + "." + spec.getFactoryMethod()
                    + "(" + argument + ")";
        }
        return modifiers + spec.getTypeFqn() + " " + variableName + " = " + initializer + ";";
    }

    @Nullable
    private static PsiClass findClass(@NotNull Project project, @NotNull String fqn) {
        return JavaPsiFacade.getInstance(project).findClass(fqn, GlobalSearchScope.allScope(project));
    }
}
