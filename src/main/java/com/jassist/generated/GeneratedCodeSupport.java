package com.jassist.generated;

import com.intellij.openapi.project.Project;
import com.intellij.pom.java.LanguageLevel;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAnnotationMemberValue;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiJavaCodeReferenceElement;
import com.intellij.psi.PsiModifierList;
import com.intellij.psi.PsiModifierListOwner;
import com.intellij.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.util.PsiUtil;
import com.jassist.settings.JassistSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 生成代码标记与识别。
 *
 * <p>启用注解模式后：新生成的代码带 {@code @Generated("jassist")}，
 * 且该注解优先于方法结构判断；没有注解的代码仍使用结构判断。</p>
 */
public final class GeneratedCodeSupport {

    public static final String JDK8_ANNOTATION = "javax.annotation.Generated";
    public static final String JDK9_ANNOTATION = "javax.annotation.processing.Generated";
    public static final String JAKARTA_ANNOTATION = "jakarta.annotation.Generated";
    public static final String GENERATOR_ID = "jassist";

    private GeneratedCodeSupport() {
    }

    public static boolean isEnabled(@NotNull Project project) {
        return JassistSettings.getInstance(project).isAddGeneratedAnnotation();
    }

    /**
     * 是否为 jassist 生成的代码。
     */
    public static boolean isMarkedGenerated(@Nullable PsiModifierListOwner owner) {
        PsiAnnotation annotation = findAnnotation(owner, true);
        return annotation != null;
    }

    /**
     * 是否带有任意 {@code @Generated} 注解（不要求 value 为 jassist）。
     */
    public static boolean hasAnyGeneratedAnnotation(@Nullable PsiModifierListOwner owner) {
        return findAnnotation(owner, false) != null;
    }

    /**
     * 给指定方法/字段添加 {@code @Generated("jassist")}。
     * 未启用注解模式、注解类不可用或已存在注解时不处理。
     */
    public static void markGenerated(@NotNull Project project, @NotNull PsiModifierListOwner owner,
                                     @NotNull PsiElement context) {
        if (!isEnabled(project) || hasAnyGeneratedAnnotation(owner)) {
            return;
        }
        String annotationFqn = chooseAnnotation(project, context);
        if (annotationFqn == null) {
            return;
        }
        PsiModifierList modifierList = owner.getModifierList();
        if (modifierList == null) {
            return;
        }

        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiAnnotation annotation = factory.createAnnotationFromText(
                "@" + annotationFqn + "(\"" + GENERATOR_ID + "\")", context);
        PsiElement firstChild = modifierList.getFirstChild();
        PsiElement added = firstChild == null
                ? modifierList.add(annotation)
                : modifierList.addBefore(annotation, firstChild);
        if (added instanceof PsiAnnotation) {
            JavaCodeStyleManager.getInstance(project).shortenClassReferences(added);
        }
    }

    /**
     * Java 8 使用 {@code javax.annotation.Generated}，Java 9+ 使用
     * {@code javax.annotation.processing.Generated}。
     *
     * @return 可用的注解全限定名；当前项目 classpath 中不存在时返回 {@code null}
     */
    @Nullable
    public static String chooseAnnotation(@NotNull Project project, @NotNull PsiElement context) {
        String fqn = PsiUtil.getLanguageLevel(context).isAtLeast(LanguageLevel.JDK_1_9)
                ? JDK9_ANNOTATION
                : JDK8_ANNOTATION;
        return JavaPsiFacade.getInstance(project)
                .findClass(fqn, GlobalSearchScope.allScope(project)) == null ? null : fqn;
    }

    @Nullable
    private static PsiAnnotation findAnnotation(@Nullable PsiModifierListOwner owner, boolean requireJassist) {
        if (owner == null) {
            return null;
        }
        PsiModifierList modifierList = owner.getModifierList();
        if (modifierList == null) {
            return null;
        }
        for (PsiAnnotation annotation : modifierList.getAnnotations()) {
            if (!isGeneratedAnnotation(annotation)) {
                continue;
            }
            if (!requireJassist || hasJassistValue(annotation)) {
                return annotation;
            }
        }
        return null;
    }

    private static boolean isGeneratedAnnotation(@NotNull PsiAnnotation annotation) {
        String qualifiedName = annotation.getQualifiedName();
        if (JDK8_ANNOTATION.equals(qualifiedName)
                || JDK9_ANNOTATION.equals(qualifiedName)
                || JAKARTA_ANNOTATION.equals(qualifiedName)) {
            return true;
        }
        // 注解类无法解析时，仅匹配全限定名形式的注解引用，避免误判字符串内容
        PsiJavaCodeReferenceElement reference = annotation.getNameReferenceElement();
        if (reference == null) {
            return false;
        }
        String referenceText = reference.getText();
        return referenceText.contains(JDK8_ANNOTATION)
                || referenceText.contains(JDK9_ANNOTATION)
                || referenceText.contains(JAKARTA_ANNOTATION);
    }

    private static boolean hasJassistValue(@NotNull PsiAnnotation annotation) {
        PsiAnnotationMemberValue value = annotation.findAttributeValue("value");
        return value != null && value.getText().contains("\"" + GENERATOR_ID + "\"");
    }
}
