package com.jassist.constructor;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.JavaTokenType;
import com.intellij.psi.PsiAnonymousClass;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAssignmentExpression;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiCodeBlock;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiExpression;
import com.intellij.psi.PsiExpressionStatement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaCodeReferenceElement;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiMethodCallExpression;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiModifierList;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiPrimitiveType;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceExpression;
import com.intellij.psi.PsiStatement;
import com.intellij.psi.PsiThisExpression;
import com.intellij.psi.PsiTypeElement;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.searches.ReferencesSearch;
import com.intellij.psi.util.TypeConversionUtil;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 必需字段构造器的生成与刷新。
 */
public final class ConstructorGenerator {

    private static final Set<String> NON_NULL_SIMPLE_NAMES = Set.of("NonNull", "NotNull", "Nonnull");

    private ConstructorGenerator() {
    }

    public static final class Result {
        private final boolean changed;
        private final boolean signatureChanged;
        private final int callSiteCount;
        private final List<String> callSiteFiles;
        private final String warning;

        private Result(boolean changed, boolean signatureChanged, int callSiteCount,
                       @NotNull List<String> callSiteFiles, @Nullable String warning) {
            this.changed = changed;
            this.signatureChanged = signatureChanged;
            this.callSiteCount = callSiteCount;
            this.callSiteFiles = callSiteFiles;
            this.warning = warning;
        }

        public static Result noChange() {
            return new Result(false, false, 0, List.of(), null);
        }

        public static Result warning(@NotNull String warning) {
            return new Result(false, false, 0, List.of(), warning);
        }

        public static Result changed(boolean signatureChanged, @NotNull List<PsiReference> references) {
            List<String> files = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (PsiReference reference : references) {
                PsiFile file = reference.getElement().getContainingFile();
                if (file != null && seen.add(file.getName())) {
                    files.add(file.getName());
                }
            }
            return new Result(true, signatureChanged, references.size(), files, null);
        }

        public boolean isChanged() {
            return changed;
        }

        public boolean isSignatureChanged() {
            return signatureChanged;
        }

        public int getCallSiteCount() {
            return callSiteCount;
        }

        public @NotNull List<String> getCallSiteFiles() {
            return callSiteFiles;
        }

        public @Nullable String getWarning() {
            return warning;
        }
    }

    public static boolean canGenerate(@Nullable PsiClass psiClass) {
        return isSupportedClass(psiClass) && !getRequiredFields(psiClass).isEmpty();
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

    public static @NotNull List<PsiField> getRequiredFields(@Nullable PsiClass psiClass) {
        List<PsiField> result = new ArrayList<>();
        if (psiClass == null) {
            return result;
        }
        for (PsiField field : psiClass.getFields()) {
            if (field.hasModifierProperty(PsiModifier.STATIC)
                    || field.getInitializer() != null
                    || field.getName() == null) {
                continue;
            }
            if (field.hasModifierProperty(PsiModifier.FINAL) || hasNonNullAnnotation(field)) {
                result.add(field);
            }
        }
        return result;
    }

    public static @NotNull Result generate(@NotNull Project project, @NotNull PsiClass psiClass) {
        if (!isSupportedClass(psiClass)) {
            return Result.noChange();
        }
        List<PsiField> requiredFields = getRequiredFields(psiClass);
        if (requiredFields.isEmpty()) {
            return Result.noChange();
        }

        PsiMethod existing = findManagedConstructor(psiClass, requiredFields);
        List<PsiReference> references = existing == null
                ? List.of()
                : new ArrayList<>(ReferencesSearch.search(
                        existing, GlobalSearchScope.projectScope(project)).findAll());

        List<ParamPlan> plan = buildPlan(psiClass, existing, requiredFields);
        if (plan.isEmpty()) {
            return Result.noChange();
        }

        SuperResolution superResolution = resolveSuper(project, psiClass, existing, plan);
        if (superResolution.warning != null) {
            return Result.warning(superResolution.warning);
        }

        boolean signatureChanged = existing != null && !sameSignature(existing, plan);
        boolean simpleConstructor = existing == null || isSimpleConstructor(existing);
        JassistSettings settings = JassistSettings.getInstance(project);

        WriteCommandAction.runWriteCommandAction(
                project,
                "jassist: 生成构造器",
                null,
                () -> apply(project, psiClass, existing, plan, superResolution, simpleConstructor, settings),
                psiClass.getContainingFile()
        );
        return Result.changed(signatureChanged, references);
    }

    private static void apply(@NotNull Project project, @NotNull PsiClass psiClass,
                              @Nullable PsiMethod existing, @NotNull List<ParamPlan> plan,
                              @NotNull SuperResolution superResolution, boolean simpleConstructor,
                              @NotNull JassistSettings settings) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiMethod constructor = existing;
        boolean created = false;
        if (constructor == null) {
            constructor = factory.createConstructor(psiClass.getName());
            PsiMethod firstMethod = findFirstMethod(psiClass);
            PsiElement added = firstMethod == null
                    ? psiClass.add(constructor)
                    : psiClass.addBefore(constructor, firstMethod);
            if (added instanceof PsiMethod) {
                constructor = (PsiMethod) added;
            }
            created = true;
        }

        Set<String> removedParameterNames = removedParameterNames(existing, plan);
        updateParameters(project, constructor, plan, factory);

        if (simpleConstructor || created) {
            rebuildBody(constructor, plan, superResolution.superText, settings, factory);
        } else {
            updateComplexBody(constructor, plan, superResolution.superText, settings, factory,
                    removedParameterNames);
        }

        if (created || simpleConstructor || GeneratedCodeSupport.isMarkedGenerated(constructor)) {
            GeneratedCodeSupport.markGenerated(project, constructor, constructor);
        }
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(constructor);
        CodeStyleManager.getInstance(project).reformat(constructor);
    }

    @Nullable
    private static PsiMethod findFirstMethod(@NotNull PsiClass psiClass) {
        for (PsiElement child : psiClass.getChildren()) {
            if (child instanceof PsiMethod && !((PsiMethod) child).isConstructor()) {
                return (PsiMethod) child;
            }
        }
        return null;
    }

    @Nullable
    private static PsiMethod findManagedConstructor(@NotNull PsiClass psiClass,
                                                    @NotNull List<PsiField> requiredFields) {
        PsiMethod[] constructors = psiClass.getConstructors();
        if (GeneratedCodeSupport.isEnabled(psiClass.getProject())) {
            for (PsiMethod constructor : constructors) {
                if (GeneratedCodeSupport.isMarkedGenerated(constructor)) {
                    return constructor;
                }
            }
        }

        Set<String> names = new HashSet<>();
        for (PsiField field : requiredFields) {
            names.add(field.getName());
        }
        PsiMethod best = null;
        int bestScore = 0;
        for (PsiMethod constructor : constructors) {
            int score = 0;
            for (PsiParameter parameter : constructor.getParameterList().getParameters()) {
                if (names.contains(parameter.getName()) || findAssignedFieldName(constructor, parameter) != null) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = constructor;
            }
        }
        return best;
    }

    private static @NotNull List<ParamPlan> buildPlan(@NotNull PsiClass psiClass,
                                                      @Nullable PsiMethod existing,
                                                      @NotNull List<PsiField> requiredFields) {
        List<ParamPlan> result = new ArrayList<>();
        Set<PsiField> used = new LinkedHashSet<>();
        if (existing != null) {
            for (PsiParameter parameter : existing.getParameterList().getParameters()) {
                PsiField field = findMappedField(psiClass, requiredFields, parameter, existing);
                if (field != null && used.add(field)) {
                    result.add(new ParamPlan(parameter, field, parameter.getName()));
                }
            }
        }
        for (PsiField field : requiredFields) {
            if (used.add(field)) {
                result.add(new ParamPlan(null, field, field.getName()));
            }
        }
        return result;
    }

    @Nullable
    private static PsiField findMappedField(@NotNull PsiClass psiClass,
                                            @NotNull List<PsiField> requiredFields,
                                            @NotNull PsiParameter parameter,
                                            @NotNull PsiMethod constructor) {
        for (PsiField field : requiredFields) {
            if (field.getName().equals(parameter.getName())) {
                return field;
            }
        }
        String assignedField = findAssignedFieldName(constructor, parameter);
        if (assignedField != null) {
            for (PsiField field : requiredFields) {
                if (field.getName().equals(assignedField)) {
                    return field;
                }
            }
        }
        return null;
    }

    @Nullable
    private static String findAssignedFieldName(@NotNull PsiMethod constructor,
                                                @NotNull PsiParameter parameter) {
        PsiCodeBlock body = constructor.getBody();
        if (body == null) {
            return null;
        }
        for (PsiStatement statement : body.getStatements()) {
            PsiExpression expression = expressionOf(statement);
            if (expression instanceof PsiAssignmentExpression) {
                PsiAssignmentExpression assignment = (PsiAssignmentExpression) expression;
                if (assignment.getOperationTokenType() != JavaTokenType.EQ) {
                    continue;
                }
                String fieldName = fieldNameOf(assignment.getLExpression());
                if (fieldName != null && parameter.getName().equals(referenceName(assignment.getRExpression()))) {
                    return fieldName;
                }
            }
        }
        return null;
    }

    private static void updateParameters(@NotNull Project project, @NotNull PsiMethod constructor,
                                         @NotNull List<ParamPlan> plan, @NotNull PsiElementFactory factory) {
        Set<PsiParameter> keep = new HashSet<>();
        for (ParamPlan paramPlan : plan) {
            if (paramPlan.existing != null) {
                keep.add(paramPlan.existing);
            }
        }
        for (PsiParameter parameter : constructor.getParameterList().getParameters()) {
            if (!keep.contains(parameter)) {
                parameter.delete();
            }
        }
        for (ParamPlan paramPlan : plan) {
            PsiField field = paramPlan.field;
            if (paramPlan.existing == null) {
                constructor.getParameterList().add(
                        factory.createParameter(paramPlan.name, field.getType()));
            } else if (!field.getType().equals(paramPlan.existing.getType())) {
                PsiTypeElement typeElement = paramPlan.existing.getTypeElement();
                if (typeElement != null) {
                    typeElement.replace(factory.createTypeElement(field.getType()));
                }
            }
        }
    }

    private static void rebuildBody(@NotNull PsiMethod constructor,
                                    @NotNull List<ParamPlan> plan, @Nullable String superText,
                                    @NotNull JassistSettings settings, @NotNull PsiElementFactory factory) {
        StringBuilder bodyText = new StringBuilder("{\n");
        if (superText != null) {
            bodyText.append("    ").append(superText).append('\n');
        }
        for (ParamPlan paramPlan : plan) {
            bodyText.append("    ").append(assignmentText(paramPlan, settings)).append('\n');
        }
        bodyText.append('}');

        PsiCodeBlock newBody = factory.createCodeBlockFromText(bodyText.toString(), constructor);
        PsiCodeBlock oldBody = constructor.getBody();
        if (oldBody != null) {
            oldBody.replace(newBody);
        }
    }

    private static void updateComplexBody(@NotNull PsiMethod constructor,
                                          @NotNull List<ParamPlan> plan, @Nullable String superText,
                                          @NotNull JassistSettings settings,
                                          @NotNull PsiElementFactory factory,
                                          @NotNull Set<String> removedParameterNames) {
        PsiCodeBlock body = constructor.getBody();
        if (body == null) {
            return;
        }
        if (!removedParameterNames.isEmpty()) {
            for (PsiStatement statement : new ArrayList<>(List.of(body.getStatements()))) {
                if (isAssignmentFromParameters(statement, removedParameterNames)) {
                    statement.delete();
                }
            }
        }
        if (superText != null && !hasSpecialCall(body)) {
            PsiStatement superStatement = factory.createStatementFromText(superText, constructor);
            PsiElement first = body.getFirstChild();
            if (first != null) {
                body.addBefore(superStatement, first);
            }
        }
        for (ParamPlan paramPlan : plan) {
            if (paramPlan.existing == null) {
                body.add(factory.createStatementFromText(
                        assignmentText(paramPlan, settings), constructor));
            }
        }
    }

    @NotNull
    private static Set<String> removedParameterNames(@Nullable PsiMethod existing,
                                                     @NotNull List<ParamPlan> plan) {
        if (existing == null) {
            return Set.of();
        }
        Set<String> keep = new HashSet<>();
        for (ParamPlan paramPlan : plan) {
            if (paramPlan.existing != null) {
                keep.add(paramPlan.existing.getName());
            }
        }
        Set<String> removed = new HashSet<>();
        for (PsiParameter parameter : existing.getParameterList().getParameters()) {
            if (!keep.contains(parameter.getName())) {
                removed.add(parameter.getName());
            }
        }
        return removed;
    }

    private static boolean isAssignmentFromParameters(@NotNull PsiStatement statement,
                                                      @NotNull Set<String> parameterNames) {
        PsiExpression expression = expressionOf(statement);
        if (!(expression instanceof PsiAssignmentExpression)) {
            return false;
        }
        PsiAssignmentExpression assignment = (PsiAssignmentExpression) expression;
        if (assignment.getOperationTokenType() != JavaTokenType.EQ
                || fieldNameOf(assignment.getLExpression()) == null) {
            return false;
        }
        String rightName = referenceName(assignment.getRExpression());
        return rightName != null && parameterNames.contains(rightName);
    }

    private static @NotNull String assignmentText(@NotNull ParamPlan plan,
                                                  @NotNull JassistSettings settings) {
        String prefix = "this." + plan.field.getName() + " = ";
        if (settings.isConstructorNullCheck()
                && hasNonNullAnnotation(plan.field)
                && !(plan.field.getType() instanceof PsiPrimitiveType)) {
            return prefix + "java.util.Objects.requireNonNull(" + plan.name + ", \""
                    + plan.field.getName() + "\");";
        }
        return prefix + plan.name + ";";
    }

    private static boolean sameSignature(@NotNull PsiMethod constructor, @NotNull List<ParamPlan> plan) {
        PsiParameter[] parameters = constructor.getParameterList().getParameters();
        if (parameters.length != plan.size()) {
            return false;
        }
        for (int i = 0; i < parameters.length; i++) {
            if (!parameters[i].getType().equals(plan.get(i).field.getType())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSimpleConstructor(@NotNull PsiMethod constructor) {
        PsiCodeBlock body = constructor.getBody();
        if (body == null) {
            return false;
        }
        PsiStatement[] statements = body.getStatements();
        int start = 0;
        if (statements.length > 0 && isSpecialCall(statements[0])) {
            if (isThisCall(statements[0])) {
                return false;
            }
            start = 1;
        }
        for (int i = start; i < statements.length; i++) {
            if (!isFieldAssignment(statements[i], constructor)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isFieldAssignment(@NotNull PsiStatement statement,
                                             @NotNull PsiMethod constructor) {
        PsiExpression expression = expressionOf(statement);
        if (!(expression instanceof PsiAssignmentExpression)) {
            return false;
        }
        PsiAssignmentExpression assignment = (PsiAssignmentExpression) expression;
        if (assignment.getOperationTokenType() != JavaTokenType.EQ) {
            return false;
        }
        if (fieldNameOf(assignment.getLExpression()) == null) {
            return false;
        }
        PsiExpression right = assignment.getRExpression();
        if (right == null) {
            return false;
        }
        if (referenceName(right) != null) {
            return resolvesToParameter(right, constructor);
        }
        if (right instanceof PsiMethodCallExpression) {
            return right.getText().contains("Objects.requireNonNull");
        }
        return false;
    }

    private static boolean resolvesToParameter(@NotNull PsiExpression expression,
                                               @NotNull PsiMethod constructor) {
        if (!(expression instanceof PsiReferenceExpression)) {
            return false;
        }
        PsiElement resolved = ((PsiReferenceExpression) expression).resolve();
        if (!(resolved instanceof PsiParameter)) {
            return false;
        }
        for (PsiParameter parameter : constructor.getParameterList().getParameters()) {
            if (parameter.equals(resolved)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static String referenceName(@Nullable PsiExpression expression) {
        return expression instanceof PsiReferenceExpression
                ? ((PsiReferenceExpression) expression).getReferenceName()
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

    @Nullable
    private static PsiExpression expressionOf(@Nullable PsiStatement statement) {
        return statement instanceof PsiExpressionStatement
                ? ((PsiExpressionStatement) statement).getExpression()
                : null;
    }

    private static boolean hasSpecialCall(@NotNull PsiCodeBlock body) {
        PsiStatement[] statements = body.getStatements();
        return statements.length > 0 && isSpecialCall(statements[0]);
    }

    private static boolean isSpecialCall(@NotNull PsiStatement statement) {
        PsiExpression expression = expressionOf(statement);
        if (!(expression instanceof PsiMethodCallExpression)) {
            return false;
        }
        String text = ((PsiMethodCallExpression) expression).getMethodExpression().getText();
        return "super".equals(text) || "this".equals(text);
    }

    private static boolean isThisCall(@NotNull PsiStatement statement) {
        PsiExpression expression = expressionOf(statement);
        return expression instanceof PsiMethodCallExpression
                && "this".equals(((PsiMethodCallExpression) expression).getMethodExpression().getText());
    }

    @NotNull
    private static SuperResolution resolveSuper(@NotNull Project project, @NotNull PsiClass psiClass,
                                                @Nullable PsiMethod existing,
                                                @NotNull List<ParamPlan> plan) {
        if (existing != null) {
            PsiCodeBlock body = existing.getBody();
            if (body != null) {
                PsiStatement[] statements = body.getStatements();
                if (statements.length > 0 && isSpecialCall(statements[0])) {
                    return new SuperResolution(isThisCall(statements[0]) ? null : statements[0].getText(), null);
                }
            }
        }

        PsiClass superClass = psiClass.getSuperClass();
        if (superClass == null || "java.lang.Object".equals(superClass.getQualifiedName())) {
            return new SuperResolution(null, null);
        }
        PsiMethod[] constructors = superClass.getConstructors();
        if (constructors.length == 0) {
            return new SuperResolution(null, null);
        }
        JavaPsiFacade facade = JavaPsiFacade.getInstance(project);
        for (PsiMethod constructor : constructors) {
            if (constructor.getParameterList().getParametersCount() == 0
                    && facade.getResolveHelper().isAccessible(constructor, psiClass, null)) {
                return new SuperResolution(null, null);
            }
        }

        List<SuperCandidate> candidates = new ArrayList<>();
        for (PsiMethod constructor : constructors) {
            if (!facade.getResolveHelper().isAccessible(constructor, psiClass, null)
                    || constructor.getParameterList().getParametersCount() == 0) {
                continue;
            }
            List<String> byName = matchByName(constructor, plan);
            if (byName != null) {
                candidates.add(new SuperCandidate(byName));
                continue;
            }
            List<String> byType = matchByType(constructor, plan);
            if (byType != null) {
                candidates.add(new SuperCandidate(byType));
            }
        }
        if (candidates.size() == 1) {
            List<String> arguments = candidates.get(0).arguments;
            return new SuperResolution("super(" + String.join(", ", arguments) + ");", null);
        }
        return new SuperResolution(null,
                "父类 " + superClass.getName() + " 没有可访问的无参构造器，且无法唯一匹配父类构造器。"
                        + "请手动添加 super(...) 后重试。");
    }

    @Nullable
    private static List<String> matchByName(@NotNull PsiMethod constructor, @NotNull List<ParamPlan> plan) {
        List<ParamPlan> remaining = new ArrayList<>(plan);
        List<String> arguments = new ArrayList<>();
        for (PsiParameter parameter : constructor.getParameterList().getParameters()) {
            ParamPlan matched = null;
            for (ParamPlan candidate : remaining) {
                if (candidate.name.equals(parameter.getName())
                        && TypeConversionUtil.isAssignable(parameter.getType(), candidate.field.getType())) {
                    matched = candidate;
                    break;
                }
            }
            if (matched == null) {
                return null;
            }
            remaining.remove(matched);
            arguments.add(matched.name);
        }
        return arguments;
    }

    @Nullable
    private static List<String> matchByType(@NotNull PsiMethod constructor, @NotNull List<ParamPlan> plan) {
        PsiParameter[] parameters = constructor.getParameterList().getParameters();
        if (parameters.length != plan.size()) {
            return null;
        }
        List<String> arguments = new ArrayList<>();
        for (int i = 0; i < parameters.length; i++) {
            if (!TypeConversionUtil.isAssignable(parameters[i].getType(), plan.get(i).field.getType())) {
                return null;
            }
            arguments.add(plan.get(i).name);
        }
        return arguments;
    }

    private static boolean hasNonNullAnnotation(@NotNull PsiField field) {
        PsiModifierList modifierList = field.getModifierList();
        if (modifierList == null) {
            return false;
        }
        for (PsiAnnotation annotation : modifierList.getAnnotations()) {
            PsiJavaCodeReferenceElement reference = annotation.getNameReferenceElement();
            if (reference != null && NON_NULL_SIMPLE_NAMES.contains(reference.getReferenceName())) {
                return true;
            }
        }
        return false;
    }

    private static final class ParamPlan {
        private final PsiParameter existing;
        private final PsiField field;
        private final String name;

        private ParamPlan(@Nullable PsiParameter existing, @NotNull PsiField field, @NotNull String name) {
            this.existing = existing;
            this.field = field;
            this.name = name;
        }
    }

    private static final class SuperResolution {
        private final String superText;
        private final String warning;

        private SuperResolution(@Nullable String superText, @Nullable String warning) {
            this.superText = superText;
            this.warning = warning;
        }
    }

    private static final class SuperCandidate {
        private final List<String> arguments;

        private SuperCandidate(@NotNull List<String> arguments) {
            this.arguments = arguments;
        }
    }
}
