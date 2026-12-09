package com.jassist.accessor;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.JavaTokenType;
import com.intellij.psi.PsiAnonymousClass;
import com.intellij.psi.PsiAssignmentExpression;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiCodeBlock;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiEnumConstant;
import com.intellij.psi.PsiExpression;
import com.intellij.psi.PsiExpressionStatement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiReferenceExpression;
import com.intellij.psi.PsiReturnStatement;
import com.intellij.psi.PsiStatement;
import com.intellij.psi.PsiThisExpression;
import com.intellij.psi.PsiType;
import com.intellij.psi.PsiTypeElement;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.javadoc.PsiDocComment;
import com.intellij.psi.util.PropertyUtil;
import com.intellij.psi.util.PsiTreeUtil;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;
import com.jassist.settings.SetterStyle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 为当前类中的非静态字段生成或刷新 getter / setter。
 *
 * <p>刷新规则：</p>
 * <ul>
 *     <li>始终生成 getter；字段为 {@code final} 时不生成 setter。</li>
 *     <li>已有 accessor 原地更新返回类型/参数类型和注释，方法体保持不变。</li>
 *     <li>字段被删除或改名后，指向不存在字段的简单 accessor 会被删除。</li>
 *     <li>只处理字段声明所在的当前类，不处理父类、子类或其他类。</li>
 *     <li>{@code static} 字段完全跳过。</li>
 * </ul>
 */
public final class AccessorGenerator {

    private static final String GET_PREFIX = "get";
    private static final String IS_PREFIX = "is";
    private static final String SET_PREFIX = "set";

    private AccessorGenerator() {
    }

    /**
     * 当前类是否适合显示“生成访问器”菜单。
     */
    public static boolean canGenerate(@Nullable PsiClass psiClass) {
        if (!isSupportedClass(psiClass)) {
            return false;
        }
        for (PsiField field : psiClass.getFields()) {
            if (isSupportedField(field)) {
                return true;
            }
        }
        return false;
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

    public static final class Result {
        private final boolean setterSignatureChanged;

        private Result(boolean setterSignatureChanged) {
            this.setterSignatureChanged = setterSignatureChanged;
        }

        public boolean isSetterSignatureChanged() {
            return setterSignatureChanged;
        }
    }

    public static @NotNull Result generate(@NotNull Project project, @NotNull PsiClass psiClass) {
        if (!isSupportedClass(psiClass)) {
            return new Result(false);
        }
        PsiFile file = psiClass.getContainingFile();
        boolean[] setterSignatureChanged = {false};
        WriteCommandAction.runWriteCommandAction(
                project,
                "jassist: 生成访问器",
                null,
                () -> doGenerate(project, psiClass, setterSignatureChanged),
                file
        );
        return new Result(setterSignatureChanged[0]);
    }

    private static void doGenerate(@NotNull Project project, @NotNull PsiClass psiClass,
                                   boolean[] setterSignatureChanged) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiMethod[] originalMethods = psiClass.getMethods();
        SetterStyle setterStyle = JassistSettings.getInstance(project).getSetterStyle();

        List<PsiField> fields = new ArrayList<>();
        Map<String, PsiField> fieldsByName = new LinkedHashMap<>();
        for (PsiField field : psiClass.getFields()) {
            if (!(field instanceof PsiEnumConstant)) {
                fieldsByName.put(field.getName(), field);
            }
            if (isSupportedField(field)) {
                fields.add(field);
            }
        }

        for (PsiField field : fields) {
            String property = propertyName(field);
            String getterName = getterName(field, property);

            PsiMethod getter = findGetter(psiClass, field, getterName);
            boolean getterCreated = false;
            if (getter == null) {
                getter = createGetter(project, psiClass, field, getterName);
                getterCreated = true;
            } else {
                updateGetter(getter, field, factory);
            }
            syncDocComment(getter, field, factory);
            markGeneratedIfNeeded(project, getter, field, getterCreated);

            if (!field.hasModifierProperty(PsiModifier.FINAL)) {
                String setterName = setterName(field, property, setterStyle);
                PsiMethod setter = findSetter(psiClass, field, setterName);
                boolean setterCreated = false;
                if (setter == null) {
                    setter = createSetter(project, psiClass, field, setterName, setterStyle);
                    setterCreated = true;
                } else {
                    if (updateSetter(setter, field, setterName, psiClass, factory, setterStyle)) {
                        setterSignatureChanged[0] = true;
                    }
                }
                syncDocComment(setter, field, factory);
                markGeneratedIfNeeded(project, setter, field, setterCreated);
            }
        }

        deleteStaleAccessors(psiClass, originalMethods, fieldsByName);
    }

    private static boolean isSupportedField(@NotNull PsiField field) {
        return !(field instanceof PsiEnumConstant)
                && !field.hasModifierProperty(PsiModifier.STATIC)
                && field.getName() != null
                && !field.getName().isEmpty();
    }

    private static boolean isPrimitiveBoolean(@NotNull PsiField field) {
        return PsiType.BOOLEAN.equals(field.getType());
    }

    /**
     * JavaBeans 属性名。boolean 字段 {@code isActive} 的属性名为 {@code active}。
     */
    private static String propertyName(@NotNull PsiField field) {
        String name = field.getName();
        if (isPrimitiveBoolean(field)
                && name.length() > 2
                && name.startsWith(IS_PREFIX)
                && Character.isUpperCase(name.charAt(2))) {
            return name.substring(2);
        }
        return name;
    }

    private static String getterName(@NotNull PsiField field, @NotNull String property) {
        return (isPrimitiveBoolean(field) ? IS_PREFIX : GET_PREFIX) + capitalize(property);
    }

    private static String setterName(@NotNull PsiField field, @NotNull String property,
                                     @NotNull SetterStyle style) {
        return style == SetterStyle.FLUENT
                ? field.getName()
                : SET_PREFIX + capitalize(property);
    }

    private static String capitalize(@NotNull String text) {
        if (text.isEmpty()) {
            return text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    @Nullable
    private static PsiMethod findGetter(@NotNull PsiClass psiClass, @NotNull PsiField field,
                                        @NotNull String expectedName) {
        PsiMethod exact = findMethod(psiClass, expectedName, 0);
        if (exact != null) {
            return exact;
        }
        // 兼容 boolean 类型变化或用户手写的另一种 getter 前缀
        for (PsiMethod method : psiClass.getMethods()) {
            if (method.isConstructor()
                    || method.getParameterList().getParametersCount() != 0
                    || isVoid(method.getReturnType())) {
                continue;
            }
            PsiField returnedField = PropertyUtil.getFieldOfGetter(method);
            if (field.equals(returnedField)) {
                return method;
            }
        }
        return null;
    }

    @Nullable
    private static PsiMethod findSetter(@NotNull PsiClass psiClass, @NotNull PsiField field,
                                        @NotNull String expectedName) {
        PsiMethod exact = findMethod(psiClass, expectedName, 1);
        if (exact != null) {
            return exact;
        }
        for (PsiMethod method : psiClass.getMethods()) {
            if (method.isConstructor() || method.getParameterList().getParametersCount() != 1) {
                continue;
            }
            PsiField assignedField = PropertyUtil.getFieldOfSetter(method);
            if (field.equals(assignedField)
                    || isSimpleSetterForField(method, field)
                    || setterNameMatches(method, field)) {
                return method;
            }
        }
        return null;
    }

    private static boolean setterNameMatches(@NotNull PsiMethod method, @NotNull PsiField field) {
        String name = method.getName();
        return name.equals(SET_PREFIX + capitalize(propertyName(field)))
                || name.equals(field.getName());
    }

    @Nullable
    private static PsiMethod findMethod(@NotNull PsiClass psiClass, @NotNull String name, int parameterCount) {
        for (PsiMethod method : psiClass.getMethods()) {
            if (method.isConstructor() || !name.equals(method.getName())) {
                continue;
            }
            if (method.getParameterList().getParametersCount() != parameterCount) {
                continue;
            }
            if (parameterCount == 0 && isVoid(method.getReturnType())) {
                continue;
            }
            return method;
        }
        return null;
    }

    private static boolean isVoid(@Nullable PsiType type) {
        return type == null || PsiType.VOID.equals(type);
    }

    @NotNull
    private static PsiMethod createGetter(@NotNull Project project, @NotNull PsiClass psiClass,
                                          @NotNull PsiField field, @NotNull String getterName) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiMethod getter = factory.createMethod(getterName, field.getType());
        getter.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
        PsiCodeBlock body = getter.getBody();
        if (body != null) {
            body.add(factory.createStatementFromText("return " + field.getName() + ";", getter));
        }
        PsiElement added = psiClass.add(getter);
        return added instanceof PsiMethod ? (PsiMethod) added : getter;
    }

    @NotNull
    private static PsiMethod createSetter(@NotNull Project project, @NotNull PsiClass psiClass,
                                          @NotNull PsiField field, @NotNull String setterName,
                                          @NotNull SetterStyle style) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiMethod setter = factory.createMethod(setterName, setterReturnType(project, psiClass, style));
        setter.getModifierList().setModifierProperty(PsiModifier.PUBLIC, true);
        setter.getParameterList().add(factory.createParameter(field.getName(), field.getType()));
        PsiCodeBlock body = setter.getBody();
        if (body != null) {
            body.add(factory.createStatementFromText(
                    "this." + field.getName() + " = " + field.getName() + ";", setter));
            if (style != SetterStyle.STANDARD) {
                body.add(factory.createStatementFromText("return this;", setter));
            }
        }
        PsiElement added = psiClass.add(setter);
        return added instanceof PsiMethod ? (PsiMethod) added : setter;
    }

    private static PsiType setterReturnType(@NotNull Project project, @NotNull PsiClass psiClass,
                                            @NotNull SetterStyle style) {
        return style == SetterStyle.STANDARD
                ? PsiType.VOID
                : JavaPsiFacade.getElementFactory(project).createType(psiClass);
    }

    private static void markGeneratedIfNeeded(@NotNull Project project, @NotNull PsiMethod method,
                                               @NotNull PsiField field, boolean created) {
        if (!GeneratedCodeSupport.isEnabled(project)
                || GeneratedCodeSupport.hasAnyGeneratedAnnotation(method)) {
            return;
        }
        // 新方法一定标记；已有方法只有在方法体是标准 accessor 时才标记，避免误标用户手写逻辑
        if (created || isSimpleAccessorForField(method, field)) {
            GeneratedCodeSupport.markGenerated(project, method, field);
        }
    }

    private static boolean isSimpleAccessorForField(@NotNull PsiMethod method, @NotNull PsiField field) {
        AccessorKind kind = accessorKind(method);
        if (kind == null) {
            return false;
        }
        AccessorReference reference = simpleAccessorReference(method, kind);
        if (reference == null || !field.getName().equals(reference.name)) {
            return false;
        }
        return reference.resolvedField == null || field.equals(reference.resolvedField);
    }

    private static boolean isSimpleSetterForField(@NotNull PsiMethod method, @NotNull PsiField field) {
        AccessorReference reference = simpleSetterReference(method);
        return reference != null
                && field.getName().equals(reference.name)
                && (reference.resolvedField == null || field.equals(reference.resolvedField));
    }

    private static void updateGetter(@NotNull PsiMethod getter, @NotNull PsiField field,
                                     @NotNull PsiElementFactory factory) {
        PsiType fieldType = field.getType();
        PsiTypeElement returnTypeElement = getter.getReturnTypeElement();
        if (returnTypeElement != null && !fieldType.equals(getter.getReturnType())) {
            returnTypeElement.replace(factory.createTypeElement(fieldType));
        }
    }

    private static boolean updateSetter(@NotNull PsiMethod setter, @NotNull PsiField field,
                                        @NotNull String expectedName, @NotNull PsiClass psiClass,
                                        @NotNull PsiElementFactory factory, @NotNull SetterStyle style) {
        PsiParameter[] parameters = setter.getParameterList().getParameters();
        if (parameters.length != 1) {
            return false;
        }
        boolean signatureChanged = false;
        PsiType fieldType = field.getType();
        PsiTypeElement parameterTypeElement = parameters[0].getTypeElement();
        if (parameterTypeElement != null && !fieldType.equals(parameters[0].getType())) {
            parameterTypeElement.replace(factory.createTypeElement(fieldType));
            signatureChanged = true;
        }

        if (!canConvertSetter(setter) || !isSimpleSetterForField(setter, field)) {
            return signatureChanged;
        }
        if (!expectedName.equals(setter.getName())) {
            setter.setName(expectedName);
            signatureChanged = true;
        }
        PsiType returnType = setterReturnType(setter.getProject(), psiClass, style);
        PsiType oldReturnType = setter.getReturnType();
        PsiTypeElement returnTypeElement = setter.getReturnTypeElement();
        if (returnTypeElement != null && !returnType.equals(oldReturnType)) {
            returnTypeElement.replace(factory.createTypeElement(returnType));
            signatureChanged = true;
        }
        rebuildSetterBody(setter, field, style, factory);
        return signatureChanged;
    }

    private static boolean canConvertSetter(@NotNull PsiMethod setter) {
        return setter.findSuperMethods().length == 0;
    }

    private static void rebuildSetterBody(@NotNull PsiMethod setter, @NotNull PsiField field,
                                          @NotNull SetterStyle style, @NotNull PsiElementFactory factory) {
        PsiParameter[] parameters = setter.getParameterList().getParameters();
        String parameterName = parameters.length == 1 ? parameters[0].getName() : field.getName();
        StringBuilder bodyText = new StringBuilder("{\n");
        bodyText.append("    this.").append(field.getName()).append(" = ")
                .append(parameterName).append(";\n");
        if (style != SetterStyle.STANDARD) {
            bodyText.append("    return this;\n");
        }
        bodyText.append('}');
        PsiCodeBlock newBody = factory.createCodeBlockFromText(bodyText.toString(), setter);
        PsiCodeBlock oldBody = setter.getBody();
        if (oldBody != null) {
            oldBody.replace(newBody);
        }
    }

    private static void syncDocComment(@NotNull PsiMethod method,
                                       @NotNull PsiField field, @NotNull PsiElementFactory factory) {
        String docText = fieldCommentText(field);
        if (docText == null) {
            return;
        }
        PsiDocComment methodDoc = method.getDocComment();
        if (methodDoc != null) {
            if (methodDoc.getText().equals(docText)) {
                return;
            }
            methodDoc.replace(factory.createDocCommentFromText(docText, method));
            return;
        }
        PsiDocComment newDoc = factory.createDocCommentFromText(docText, method);
        PsiElement firstChild = method.getFirstChild();
        if (firstChild != null) {
            method.addBefore(newDoc, firstChild);
        } else {
            method.add(newDoc);
        }
    }

    /**
     * 读取字段的 Javadoc；没有 Javadoc 时读取紧邻字段上方的行注释/块注释，转换为 Javadoc。
     */
    @Nullable
    private static String fieldCommentText(@NotNull PsiField field) {
        PsiDocComment docComment = field.getDocComment();
        if (docComment != null) {
            return docComment.getText();
        }

        List<PsiComment> comments = new ArrayList<>();
        // 行注释/块注释紧跟字段时，会作为字段的子节点出现在 modifier list 之前
        PsiElement child = field.getFirstChild();
        while (child != null) {
            if (child instanceof PsiComment) {
                comments.add((PsiComment) child);
                child = child.getNextSibling();
            } else if (child instanceof PsiWhiteSpace) {
                if (countNewlines(child.getText()) > 1) {
                    break;
                }
                child = child.getNextSibling();
            } else {
                break;
            }
        }
        if (comments.isEmpty()) {
            PsiElement previous = field.getPrevSibling();
            while (previous != null) {
                if (previous instanceof PsiWhiteSpace) {
                    if (countNewlines(previous.getText()) > 1) {
                        break;
                    }
                    previous = previous.getPrevSibling();
                } else if (previous instanceof PsiComment) {
                    comments.add(0, (PsiComment) previous);
                    previous = previous.getPrevSibling();
                } else {
                    break;
                }
            }
        }
        if (comments.isEmpty()) {
            return null;
        }

        List<String> lines = new ArrayList<>();
        for (PsiComment comment : comments) {
            String text = comment.getText();
            if (text.startsWith("//")) {
                lines.add(text.substring(2).trim());
            } else if (text.startsWith("/*") && text.endsWith("*/")) {
                String body = text.substring(2, text.length() - 2);
                for (String line : body.split("\\R")) {
                    String cleaned = line.trim();
                    if (cleaned.startsWith("*")) {
                        cleaned = cleaned.substring(1).trim();
                    }
                    if (!cleaned.isEmpty()) {
                        lines.add(cleaned);
                    }
                }
            }
        }
        if (lines.isEmpty()) {
            return null;
        }
        return "/**\n * " + String.join("\n * ", lines) + "\n */";
    }

    private static int countNewlines(@NotNull String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    private static void deleteStaleAccessors(@NotNull PsiClass psiClass,
                                             PsiMethod[] originalMethods,
                                             @NotNull Map<String, PsiField> fieldsByName) {
        boolean annotationMode = GeneratedCodeSupport.isEnabled(psiClass.getProject());
        Set<String> getterNames = new HashSet<>();
        Set<String> setterNames = new HashSet<>();
        Set<String> finalSetterNames = new HashSet<>();
        for (PsiField field : fieldsByName.values()) {
            String property = propertyName(field);
            String capitalized = capitalize(property);
            String standardSetter = SET_PREFIX + capitalized;
            String fluentSetter = field.getName();
            getterNames.add(GET_PREFIX + capitalized);
            if (isPrimitiveBoolean(field)) {
                getterNames.add(IS_PREFIX + capitalized);
            }
            if (field.hasModifierProperty(PsiModifier.STATIC)) {
                // static 字段不参与生成，但保留其已有 accessor
                setterNames.add(standardSetter);
                setterNames.add(fluentSetter);
            } else if (field.hasModifierProperty(PsiModifier.FINAL)) {
                finalSetterNames.add(standardSetter);
                finalSetterNames.add(fluentSetter);
            } else {
                setterNames.add(standardSetter);
                setterNames.add(fluentSetter);
            }
        }
        Set<String> expectedNames = new HashSet<>(getterNames);
        expectedNames.addAll(setterNames);

        for (PsiMethod method : originalMethods) {
            if (method.isConstructor()) {
                continue;
            }
            AccessorKind kind = accessorKind(method);
            if (kind == null) {
                continue;
            }

            // 注解优先：带 jassist @Generated 的方法直接按注解判断
            if (annotationMode && GeneratedCodeSupport.isMarkedGenerated(method)) {
                if (kind == AccessorKind.SETTER && finalSetterNames.contains(method.getName())) {
                    method.delete();
                    continue;
                }
                boolean expected = kind == AccessorKind.GETTER
                        ? getterNames.contains(method.getName())
                        : setterNames.contains(method.getName());
                if (!expected) {
                    method.delete();
                }
                continue;
            }

            AccessorReference reference = simpleAccessorReference(method, kind);
            if (reference != null) {
                PsiField target = reference.resolvedField;
                if (target != null) {
                    if (target.getContainingClass() == null || !target.getContainingClass().equals(psiClass)) {
                        // 指向父类或其他类的字段，不属于当前类的同步范围
                        continue;
                    }
                    if (target.hasModifierProperty(PsiModifier.STATIC)) {
                        // static 字段不参与生成，也不删除其现有 accessor
                        continue;
                    }
                    if (kind == AccessorKind.SETTER && target.hasModifierProperty(PsiModifier.FINAL)) {
                        method.delete();
                    }
                    continue;
                }
                // 字段引用无法解析：字段已被删除或改名
                if (!fieldsByName.containsKey(reference.name)) {
                    method.delete();
                }
                continue;
            }

            if (kind == AccessorKind.SETTER && finalSetterNames.contains(method.getName())) {
                method.delete();
                continue;
            }

            if (expectedNames.contains(method.getName())) {
                continue;
            }

            // 复杂方法体：引用了已不存在且与方法名对应的字段时，视为失效 accessor
            Set<String> referenced = referencedFields(method, psiClass);
            for (String fieldName : referenced) {
                if (!fieldsByName.containsKey(fieldName)
                        && methodMatchesField(method.getName(), kind, fieldName)) {
                    method.delete();
                    break;
                }
            }
        }
    }

    @Nullable
    private static AccessorKind accessorKind(@NotNull PsiMethod method) {
        String name = method.getName();
        int parameterCount = method.getParameterList().getParametersCount();
        if (parameterCount == 0) {
            if (isAccessorPrefix(name, GET_PREFIX) || isAccessorPrefix(name, IS_PREFIX)) {
                return isVoid(method.getReturnType()) ? null : AccessorKind.GETTER;
            }
            return null;
        }
        if (parameterCount == 1) {
            if (isAccessorPrefix(name, SET_PREFIX) || simpleSetterReference(method) != null) {
                return AccessorKind.SETTER;
            }
        }
        return null;
    }

    private static boolean isAccessorPrefix(@NotNull String methodName, @NotNull String prefix) {
        return methodName.length() > prefix.length()
                && methodName.startsWith(prefix)
                && Character.isUpperCase(methodName.charAt(prefix.length()));
    }

    @Nullable
    private static AccessorReference simpleAccessorReference(@NotNull PsiMethod method,
                                                             @NotNull AccessorKind kind) {
        if (kind == AccessorKind.SETTER) {
            return simpleSetterReference(method);
        }
        PsiCodeBlock body = method.getBody();
        if (body == null) {
            return null;
        }
        PsiStatement[] statements = body.getStatements();
        if (statements.length != 1) {
            return null;
        }
        PsiStatement statement = statements[0];
        if (statement instanceof PsiReturnStatement) {
            PsiExpression value = ((PsiReturnStatement) statement).getReturnValue();
            return fieldReference(value);
        }
        return null;
    }

    @Nullable
    private static AccessorReference simpleSetterReference(@NotNull PsiMethod method) {
        PsiCodeBlock body = method.getBody();
        if (body == null || method.getParameterList().getParametersCount() != 1) {
            return null;
        }
        String parameterName = method.getParameterList().getParameters()[0].getName();
        AccessorReference assigned = null;
        for (PsiStatement statement : body.getStatements()) {
            if (statement instanceof PsiReturnStatement) {
                PsiExpression value = ((PsiReturnStatement) statement).getReturnValue();
                if (!(value instanceof PsiThisExpression)) {
                    return null;
                }
                continue;
            }
            if (!(statement instanceof PsiExpressionStatement)) {
                return null;
            }
            PsiExpression expression = ((PsiExpressionStatement) statement).getExpression();
            if (!(expression instanceof PsiAssignmentExpression)) {
                return null;
            }
            PsiAssignmentExpression assignment = (PsiAssignmentExpression) expression;
            if (assignment.getOperationTokenType() != JavaTokenType.EQ
                    || !parameterName.equals(referenceName(assignment.getRExpression()))) {
                return null;
            }
            AccessorReference reference = fieldReference(assignment.getLExpression());
            if (reference == null || assigned != null) {
                return null;
            }
            assigned = reference;
        }
        return assigned;
    }

    @Nullable
    private static String referenceName(@Nullable PsiExpression expression) {
        return expression instanceof PsiReferenceExpression
                ? ((PsiReferenceExpression) expression).getReferenceName()
                : null;
    }

    @Nullable
    private static AccessorReference fieldReference(@Nullable PsiExpression expression) {
        if (!(expression instanceof PsiReferenceExpression)) {
            return null;
        }
        PsiReferenceExpression reference = (PsiReferenceExpression) expression;
        PsiExpression qualifier = reference.getQualifierExpression();
        if (qualifier != null && !(qualifier instanceof PsiThisExpression)) {
            return null;
        }
        String name = reference.getReferenceName();
        if (name == null) {
            return null;
        }
        PsiElement resolved = reference.resolve();
        return new AccessorReference(name, resolved instanceof PsiField ? (PsiField) resolved : null);
    }

    private static Set<String> referencedFields(@NotNull PsiMethod method, @NotNull PsiClass psiClass) {
        PsiCodeBlock body = method.getBody();
        if (body == null) {
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        for (PsiReferenceExpression reference : PsiTreeUtil.findChildrenOfType(body, PsiReferenceExpression.class)) {
            PsiExpression qualifier = reference.getQualifierExpression();
            if (qualifier != null && !(qualifier instanceof PsiThisExpression)) {
                continue;
            }
            String name = reference.getReferenceName();
            if (name == null) {
                continue;
            }
            PsiElement resolved = reference.resolve();
            if (resolved instanceof PsiField) {
                if (psiClass.equals(((PsiField) resolved).getContainingClass())) {
                    names.add(name);
                }
            } else if (resolved == null) {
                names.add(name);
            }
        }
        return names;
    }

    private static boolean methodMatchesField(@NotNull String methodName, @NotNull AccessorKind kind,
                                              @NotNull String fieldName) {
        String capitalized = capitalize(fieldName);
        if (kind == AccessorKind.GETTER) {
            if (methodName.equals(GET_PREFIX + capitalized) || methodName.equals(IS_PREFIX + capitalized)) {
                return true;
            }
            return fieldName.length() > 2
                    && fieldName.startsWith(IS_PREFIX)
                    && Character.isUpperCase(fieldName.charAt(2))
                    && methodName.equals(fieldName);
        }
        String property = fieldName;
        if (fieldName.length() > 2
                && fieldName.startsWith(IS_PREFIX)
                && Character.isUpperCase(fieldName.charAt(2))) {
            property = fieldName.substring(2);
        }
        return methodName.equals(SET_PREFIX + capitalize(property))
                || methodName.equals(fieldName);
    }

    private enum AccessorKind {
        GETTER,
        SETTER
    }

    private static final class AccessorReference {
        private final String name;
        private final PsiField resolvedField;

        private AccessorReference(@NotNull String name, @Nullable PsiField resolvedField) {
            this.name = name;
            this.resolvedField = resolvedField;
        }
    }
}
