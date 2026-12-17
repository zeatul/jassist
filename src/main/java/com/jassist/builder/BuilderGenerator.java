package com.jassist.builder;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.JavaTokenType;
import com.intellij.psi.PsiAnonymousClass;
import com.intellij.psi.PsiAssignmentExpression;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiCodeBlock;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiExpression;
import com.intellij.psi.PsiExpressionStatement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiNewExpression;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiReferenceExpression;
import com.intellij.psi.PsiReturnStatement;
import com.intellij.psi.PsiStatement;
import com.intellij.psi.PsiThisExpression;
import com.intellij.psi.PsiType;
import com.intellij.psi.PsiTypeElement;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.psi.codeStyle.JavaCodeStyleManager;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 生成和刷新静态内部 Builder。
 */
public final class BuilderGenerator {

    public static final String BUILDER_CLASS_NAME = "Builder";
    public static final String BUILDER_METHOD_NAME = "builder";
    public static final String BUILD_METHOD_NAME = "build";

    private BuilderGenerator() {
    }

    public static final class Result {
        private final boolean changed;
        private final String warning;

        private Result(boolean changed, @Nullable String warning) {
            this.changed = changed;
            this.warning = warning;
        }

        public static Result noChange() {
            return new Result(false, null);
        }

        public static Result warning(@NotNull String warning) {
            return new Result(false, warning);
        }

        public boolean isChanged() {
            return changed;
        }

        public @Nullable String getWarning() {
            return warning;
        }
    }

    public static boolean canGenerate(@Nullable PsiClass psiClass) {
        return isSupportedClass(psiClass) && !getFields(psiClass).isEmpty();
    }

    public static boolean isSupportedClass(@Nullable PsiClass psiClass) {
        return psiClass != null
                && psiClass.getName() != null
                && !psiClass.isInterface()
                && !psiClass.isEnum()
                && !psiClass.isAnnotationType()
                && !psiClass.isRecord()
                && !psiClass.hasModifierProperty(PsiModifier.ABSTRACT)
                && !(psiClass instanceof PsiAnonymousClass)
                && (psiClass.getContainingClass() == null
                        || psiClass.hasModifierProperty(PsiModifier.STATIC));
    }

    public static @NotNull List<PsiField> getFields(@Nullable PsiClass psiClass) {
        List<PsiField> result = new ArrayList<>();
        if (psiClass == null) {
            return result;
        }
        for (PsiField field : psiClass.getFields()) {
            if (!field.hasModifierProperty(PsiModifier.STATIC)
                    && field.getName() != null
                    && !field.getName().isEmpty()) {
                result.add(field);
            }
        }
        return result;
    }

    public static @NotNull Result generate(@NotNull Project project, @NotNull PsiClass psiClass) {
        if (!isSupportedClass(psiClass)) {
            return Result.noChange();
        }
        List<PsiField> fields = getFields(psiClass);
        if (fields.isEmpty()) {
            return Result.noChange();
        }

        PsiClass existingBuilder = psiClass.findInnerClassByName(BUILDER_CLASS_NAME, false);
        if (existingBuilder != null && !isManagedBuilder(psiClass, existingBuilder)) {
            return Result.warning("类中已存在名为 Builder 的内部类，且无法确认它由 jassist 生成；已跳过。");
        }

        WriteCommandAction.runWriteCommandAction(
                project,
                "jassist: 生成 Builder",
                null,
                () -> apply(project, psiClass, fields, existingBuilder),
                psiClass.getContainingFile()
        );
        return new Result(true, null);
    }

    private static void apply(@NotNull Project project, @NotNull PsiClass psiClass,
                              @NotNull List<PsiField> fields, @Nullable PsiClass existingBuilder) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiClass builder = existingBuilder != null
                ? existingBuilder
                : createBuilderClass(project, psiClass, factory);

        PsiMethod constructor = ensureConstructor(project, psiClass, fields, factory);
        ensureBuilderFactoryMethod(project, psiClass, builder, factory);
        ensureBuilderFields(psiClass, builder, fields, factory);
        ensureBuilderMethods(psiClass, builder, fields, factory);
        ensureBuildMethod(project, psiClass, builder, fields, constructor, factory);
        if (JassistSettings.getInstance(project).isBuilderToBuilder()) {
            ensureToBuilderMethod(project, psiClass, builder, fields, factory);
        }
        removeStaleMembers(builder, fields);

        GeneratedCodeSupport.markGenerated(project, builder, builder);
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(builder);
        CodeStyleManager.getInstance(project).reformat(builder);
    }

    @NotNull
    private static PsiClass createBuilderClass(@NotNull Project project, @NotNull PsiClass psiClass,
                                               @NotNull PsiElementFactory factory) {
        PsiClass builder = factory.createClass(BUILDER_CLASS_NAME);
        builder.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
        builder.getModifierList().setModifierProperty(PsiModifier.STATIC, true);
        builder.getModifierList().setModifierProperty(PsiModifier.FINAL, true);
        PsiElement added = psiClass.add(builder);
        return added instanceof PsiClass ? (PsiClass) added : builder;
    }

    @NotNull
    private static PsiMethod ensureConstructor(@NotNull Project project, @NotNull PsiClass psiClass,
                                               @NotNull List<PsiField> fields,
                                               @NotNull PsiElementFactory factory) {
        PsiMethod existing = findConstructor(psiClass, fields);
        if (existing != null) {
            return existing;
        }
        PsiMethod managed = findManagedAllArgsConstructor(psiClass);
        if (managed != null) {
            updateAllArgsConstructor(project, managed, fields, factory);
            return managed;
        }
        PsiMethod constructor = factory.createConstructor(psiClass.getName());
        constructor.getModifierList().setModifierProperty(PsiModifier.PROTECTED, true);
        for (PsiField field : fields) {
            constructor.getParameterList().add(factory.createParameter(field.getName(), field.getType()));
        }
        PsiCodeBlock body = constructor.getBody();
        if (body != null) {
            for (PsiField field : fields) {
                body.add(factory.createStatementFromText(
                        "this." + field.getName() + " = " + field.getName() + ";", constructor));
            }
        }
        PsiElement added = psiClass.add(constructor);
        PsiMethod result = added instanceof PsiMethod ? (PsiMethod) added : constructor;
        GeneratedCodeSupport.markGenerated(project, result, result);
        return result;
    }

    @Nullable
    private static PsiMethod findManagedAllArgsConstructor(@NotNull PsiClass psiClass) {
        for (PsiMethod constructor : psiClass.getConstructors()) {
            if (constructor.hasModifierProperty(PsiModifier.PUBLIC)) {
                // 不要改用户公开的构造器；优先只维护 jassist 生成的 protected 构造器
                continue;
            }
            if (isSimpleAllArgsConstructor(constructor)) {
                return constructor;
            }
        }
        return null;
    }

    private static boolean isSimpleAllArgsConstructor(@NotNull PsiMethod constructor) {
        PsiCodeBlock body = constructor.getBody();
        if (body == null || constructor.getParameterList().isEmpty()) {
            return false;
        }
        String[] parameterNames = new String[constructor.getParameterList().getParametersCount()];
        for (int i = 0; i < parameterNames.length; i++) {
            parameterNames[i] = constructor.getParameterList().getParameters()[i].getName();
        }
        PsiStatement[] statements = body.getStatements();
        if (statements.length != parameterNames.length) {
            return false;
        }
        for (int i = 0; i < statements.length; i++) {
            if (!(statements[i] instanceof PsiExpressionStatement)) {
                return false;
            }
            PsiExpression expression = ((PsiExpressionStatement) statements[i]).getExpression();
            if (!(expression instanceof PsiAssignmentExpression)) {
                return false;
            }
            PsiAssignmentExpression assignment = (PsiAssignmentExpression) expression;
            if (assignment.getOperationTokenType() != JavaTokenType.EQ
                    || !parameterNames[i].equals(fieldNameOf(assignment.getRExpression()))) {
                return false;
            }
        }
        return true;
    }

    private static void updateAllArgsConstructor(@NotNull Project project, @NotNull PsiMethod constructor,
                                                 @NotNull List<PsiField> fields,
                                                 @NotNull PsiElementFactory factory) {
        PsiParameter[] parameters = constructor.getParameterList().getParameters();
        for (PsiParameter parameter : parameters) {
            parameter.delete();
        }
        for (PsiField field : fields) {
            constructor.getParameterList().add(factory.createParameter(field.getName(), field.getType()));
        }
        PsiCodeBlock body = constructor.getBody();
        if (body != null) {
            for (PsiStatement statement : body.getStatements()) {
                statement.delete();
            }
            for (PsiField field : fields) {
                body.add(factory.createStatementFromText(
                        "this." + field.getName() + " = " + field.getName() + ";", constructor));
            }
        }
        GeneratedCodeSupport.markGenerated(project, constructor, constructor);
    }

    @Nullable
    private static PsiMethod findConstructor(@NotNull PsiClass psiClass, @NotNull List<PsiField> fields) {
        for (PsiMethod constructor : psiClass.getConstructors()) {
            PsiParameter[] parameters = constructor.getParameterList().getParameters();
            if (parameters.length != fields.size()) {
                continue;
            }
            boolean matches = true;
            for (int i = 0; i < parameters.length; i++) {
                if (!parameters[i].getType().equals(fields.get(i).getType())) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                return constructor;
            }
        }
        return null;
    }

    private static void ensureBuilderFactoryMethod(@NotNull Project project, @NotNull PsiClass psiClass,
                                                   @NotNull PsiClass builder,
                                                   @NotNull PsiElementFactory factory) {
        if (findMethod(psiClass, BUILDER_METHOD_NAME, 0) != null) {
            return;
        }
        PsiMethod method = factory.createMethod(BUILDER_METHOD_NAME, factory.createType(builder));
        method.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
        method.getModifierList().setModifierProperty(PsiModifier.STATIC, true);
        PsiCodeBlock body = method.getBody();
        if (body != null) {
            body.add(factory.createStatementFromText("return new Builder();", method));
        }
        psiClass.add(method);
    }

    private static void ensureBuilderFields(@NotNull PsiClass psiClass, @NotNull PsiClass builder,
                                            @NotNull List<PsiField> fields,
                                            @NotNull PsiElementFactory factory) {
        for (PsiField field : fields) {
            PsiField builderField = builder.findFieldByName(field.getName(), false);
            if (builderField == null) {
                builderField = factory.createField(field.getName(), field.getType());
                builderField.getModifierList().setModifierProperty(PsiModifier.PRIVATE, true);
                builder.add(builderField);
            } else if (!field.getType().equals(builderField.getType())) {
                PsiTypeElement typeElement = builderField.getTypeElement();
                if (typeElement != null) {
                    typeElement.replace(factory.createTypeElement(field.getType()));
                }
            }
        }
    }

    private static void ensureBuilderMethods(@NotNull PsiClass psiClass, @NotNull PsiClass builder,
                                             @NotNull List<PsiField> fields,
                                             @NotNull PsiElementFactory factory) {
        for (PsiField field : fields) {
            PsiMethod method = findMethod(builder, field.getName(), 1);
            if (method == null) {
                method = factory.createMethod(field.getName(), factory.createType(builder));
                method.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
                method.getParameterList().add(factory.createParameter(field.getName(), field.getType()));
                PsiCodeBlock body = method.getBody();
                if (body != null) {
                    body.add(factory.createStatementFromText(
                            "this." + field.getName() + " = " + field.getName() + ";", method));
                    body.add(factory.createStatementFromText("return this;", method));
                }
                builder.add(method);
            } else if (isSimpleBuilderMethod(method, field)) {
                updateMethodType(method, field, factory);
            }
        }
    }

    private static void updateMethodType(@NotNull PsiMethod method, @NotNull PsiField field,
                                         @NotNull PsiElementFactory factory) {
        PsiParameter[] parameters = method.getParameterList().getParameters();
        if (parameters.length == 1) {
            PsiTypeElement typeElement = parameters[0].getTypeElement();
            if (typeElement != null && !field.getType().equals(parameters[0].getType())) {
                typeElement.replace(factory.createTypeElement(field.getType()));
            }
        }
    }

    private static void ensureBuildMethod(@NotNull Project project, @NotNull PsiClass psiClass,
                                          @NotNull PsiClass builder, @NotNull List<PsiField> fields,
                                          @NotNull PsiMethod constructor,
                                          @NotNull PsiElementFactory factory) {
        PsiMethod build = findMethod(builder, BUILD_METHOD_NAME, 0);
        String arguments = buildArguments(fields);
        String returnExpression = "return new " + psiClass.getName() + "(" + arguments + ");";
        if (build == null) {
            build = factory.createMethod(BUILD_METHOD_NAME, factory.createType(psiClass));
            build.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
            PsiCodeBlock body = build.getBody();
            if (body != null) {
                body.add(factory.createStatementFromText(returnExpression, build));
            }
            builder.add(build);
            return;
        }
        if (isSimpleBuildMethod(build, psiClass)) {
            PsiType outerType = factory.createType(psiClass);
            PsiTypeElement returnTypeElement = build.getReturnTypeElement();
            if (returnTypeElement != null && !outerType.equals(build.getReturnType())) {
                returnTypeElement.replace(factory.createTypeElement(outerType));
            }
            PsiCodeBlock body = build.getBody();
            if (body != null) {
                PsiStatement[] statements = body.getStatements();
                if (statements.length == 1) {
                    statements[0].replace(factory.createStatementFromText(returnExpression, build));
                }
            }
        }
    }

    private static @NotNull String buildArguments(@NotNull List<PsiField> fields) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                result.append(", ");
            }
            result.append(fields.get(i).getName());
        }
        return result.toString();
    }

    private static void ensureToBuilderMethod(@NotNull Project project, @NotNull PsiClass psiClass,
                                              @NotNull PsiClass builder, @NotNull List<PsiField> fields,
                                              @NotNull PsiElementFactory factory) {
        PsiMethod method = findMethod(psiClass, "toBuilder", 0);
        String bodyText = toBuilderBody(fields);
        if (method == null) {
            method = factory.createMethod("toBuilder", factory.createType(builder));
            method.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
            PsiCodeBlock body = method.getBody();
            if (body != null) {
                body.add(factory.createStatementFromText(bodyText, method));
            }
            psiClass.add(method);
            GeneratedCodeSupport.markGenerated(project, method, method);
            return;
        }
        if (!isSimpleToBuilder(method, builder)) {
            return;
        }
        PsiType builderType = factory.createType(builder);
        PsiTypeElement returnTypeElement = method.getReturnTypeElement();
        if (returnTypeElement != null && !builderType.equals(method.getReturnType())) {
            returnTypeElement.replace(factory.createTypeElement(builderType));
        }
        PsiCodeBlock body = method.getBody();
        if (body != null) {
            PsiStatement[] statements = body.getStatements();
            if (statements.length == 1) {
                statements[0].replace(factory.createStatementFromText(bodyText, method));
            }
        }
        GeneratedCodeSupport.markGenerated(project, method, method);
    }

    private static @NotNull String toBuilderBody(@NotNull List<PsiField> fields) {
        StringBuilder result = new StringBuilder("return new Builder()");
        for (PsiField field : fields) {
            result.append(".").append(field.getName())
                    .append("(this.").append(field.getName()).append(")");
        }
        return result.append(';').toString();
    }

    private static boolean isSimpleToBuilder(@NotNull PsiMethod method, @NotNull PsiClass builder) {
        PsiCodeBlock body = method.getBody();
        if (body == null) {
            return false;
        }
        PsiStatement[] statements = body.getStatements();
        return statements.length == 1
                && statements[0] instanceof PsiReturnStatement
                && ((PsiReturnStatement) statements[0]).getReturnValue() != null
                && ((PsiReturnStatement) statements[0]).getReturnValue().getText().startsWith("new Builder()")
                && builder.getName() != null;
    }

    private static boolean isSimpleBuilderMethod(@NotNull PsiMethod method, @NotNull PsiField field) {
        PsiCodeBlock body = method.getBody();
        if (body == null || method.getParameterList().getParametersCount() != 1) {
            return false;
        }
        PsiStatement[] statements = body.getStatements();
        if (statements.length != 2) {
            return false;
        }
        PsiExpression first = expressionOf(statements[0]);
        if (!(first instanceof PsiAssignmentExpression)
                || !(statements[1] instanceof PsiReturnStatement)) {
            return false;
        }
        PsiAssignmentExpression assignment = (PsiAssignmentExpression) first;
        if (assignment.getOperationTokenType() != JavaTokenType.EQ
                || !field.getName().equals(fieldNameOf(assignment.getLExpression()))) {
            return false;
        }
        PsiExpression returnValue = ((PsiReturnStatement) statements[1]).getReturnValue();
        return returnValue instanceof PsiThisExpression;
    }

    private static boolean isSimpleBuildMethod(@NotNull PsiMethod build, @NotNull PsiClass psiClass) {
        PsiCodeBlock body = build.getBody();
        if (body == null) {
            return false;
        }
        PsiStatement[] statements = body.getStatements();
        if (statements.length != 1 || !(statements[0] instanceof PsiReturnStatement)) {
            return false;
        }
        PsiExpression value = ((PsiReturnStatement) statements[0]).getReturnValue();
        return value instanceof PsiNewExpression
                && ((PsiNewExpression) value).getClassReference() != null
                && psiClass.getName() != null
                && psiClass.getName().equals(((PsiNewExpression) value)
                        .getClassReference().getReferenceName());
    }

    @Nullable
    private static PsiExpression expressionOf(@Nullable PsiStatement statement) {
        return statement instanceof PsiExpressionStatement
                ? ((PsiExpressionStatement) statement).getExpression()
                : statement instanceof PsiReturnStatement
                        ? ((PsiReturnStatement) statement).getReturnValue()
                        : null;
    }

    @Nullable
    private static String fieldNameOf(@Nullable PsiExpression expression) {
        if (!(expression instanceof PsiReferenceExpression)) {
            return null;
        }
        PsiReferenceExpression reference = (PsiReferenceExpression) expression;
        PsiExpression qualifier = reference.getQualifierExpression();
        if (qualifier != null && !(qualifier instanceof PsiThisExpression)) {
            return null;
        }
        return reference.getReferenceName();
    }

    private static void removeStaleMembers(@NotNull PsiClass builder, @NotNull List<PsiField> fields) {
        Set<String> names = new HashSet<>();
        for (PsiField field : fields) {
            names.add(field.getName());
        }
        for (PsiMethod method : builder.getMethods()) {
            if (method.isConstructor() || names.contains(method.getName())
                    || method.getParameterList().getParametersCount() != 1) {
                continue;
            }
            if (isSimpleGeneratedBuilderMethod(method)) {
                method.delete();
                PsiField field = builder.findFieldByName(method.getName(), false);
                if (field != null && field.hasModifierProperty(PsiModifier.PRIVATE)) {
                    field.delete();
                }
            }
        }
    }

    private static boolean isSimpleGeneratedBuilderMethod(@NotNull PsiMethod method) {
        PsiCodeBlock body = method.getBody();
        if (body == null) {
            return false;
        }
        PsiStatement[] statements = body.getStatements();
        if (statements.length != 2) {
            return false;
        }
        PsiExpression first = expressionOf(statements[0]);
        if (!(first instanceof PsiAssignmentExpression)
                || !(statements[1] instanceof PsiReturnStatement)) {
            return false;
        }
        PsiAssignmentExpression assignment = (PsiAssignmentExpression) first;
        return assignment.getOperationTokenType() == JavaTokenType.EQ
                && method.getName().equals(fieldNameOf(assignment.getLExpression()))
                && ((PsiReturnStatement) statements[1]).getReturnValue() instanceof PsiThisExpression;
    }

    private static boolean isManagedBuilder(@NotNull PsiClass outer, @NotNull PsiClass builder) {
        return GeneratedCodeSupport.isMarkedGenerated(builder)
                || (findMethod(builder, BUILD_METHOD_NAME, 0) != null
                        && findMethod(outer, BUILDER_METHOD_NAME, 0) != null);
    }

    @Nullable
    private static PsiMethod findMethod(@NotNull PsiClass psiClass, @NotNull String name,
                                        int parameterCount) {
        for (PsiMethod method : psiClass.getMethods()) {
            if (method.isConstructor() || !name.equals(method.getName())
                    || method.getParameterList().getParametersCount() != parameterCount) {
                continue;
            }
            return method;
        }
        return null;
    }
}
