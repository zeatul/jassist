package com.jassist.builder;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.roots.LanguageLevelProjectExtension;
import com.intellij.pom.java.LanguageLevel;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElementFactory;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;

public class BuilderGeneratorTest extends BasePlatformTestCase {

    public void testGeneratesBuilder() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private int age;\n"
                + "}\n");

        BuilderGenerator.Result result = generate(psiClass);

        assertTrue(result.isChanged());
        PsiClass builder = builder(psiClass);
        assertNotNull(builder);
        assertTrue(builder.hasModifierProperty("static"));
        assertTrue(builder.hasModifierProperty("final"));
        assertNotNull(findMethod(psiClass, "builder", 0));
        assertNotNull(builder.findFieldByName("name", false));
        assertNotNull(builder.findFieldByName("age", false));
        assertNotNull(findMethod(builder, "name", 1));
        assertNotNull(findMethod(builder, "age", 1));
        PsiMethod build = findMethod(builder, "build", 0);
        assertNotNull(build);
        assertEquals("User", build.getReturnType().getPresentableText());
        assertTrue(build.getBody().getText().contains("new User(name, age)"));
        assertNotNull(findConstructor(psiClass, 2));
    }

    public void testUsesExistingAllArgsConstructor() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private int age;\n"
                + "    public User(String name, int age) {\n"
                + "        this.name = name;\n"
                + "        this.age = age;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertEquals(1, psiClass.getConstructors().length);
        PsiMethod build = findMethod(builder(psiClass), "build", 0);
        assertNotNull(build);
        assertTrue(build.getBody().getText().contains("new User(name, age)"));
    }

    public void testRefreshAddsField() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");
        generate(psiClass);

        addField(psiClass, "age", "int");
        generate(psiClass);

        PsiClass builder = builder(psiClass);
        assertNotNull(builder.findFieldByName("age", false));
        assertNotNull(findMethod(builder, "age", 1));
        PsiMethod build = findMethod(builder, "build", 0);
        assertNotNull(build);
        assertTrue(build.getBody().getText().contains("new User(name, age)"));
        assertEquals(1, psiClass.getConstructors().length);
    }

    public void testRefreshRemovesField() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    private int age;\n"
                + "}\n");
        generate(psiClass);

        removeField(psiClass, "age");
        generate(psiClass);

        PsiClass builder = builder(psiClass);
        assertNull(builder.findFieldByName("age", false));
        assertNull(findMethod(builder, "age", 1));
        PsiMethod build = findMethod(builder, "build", 0);
        assertNotNull(build);
        assertTrue(build.getBody().getText().contains("new User(name)"));
        assertEquals(1, psiClass.getConstructors().length);
        assertEquals(1, psiClass.getConstructors()[0].getParameterList().getParametersCount());
    }

    public void testIdempotent() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);
        generate(psiClass);

        assertEquals(1, countInnerClasses(psiClass, "Builder"));
        PsiClass builder = builder(psiClass);
        assertEquals(1, countMethods(builder, "name"));
        assertEquals(1, countMethods(builder, "build"));
    }

    public void testUnmanagedBuilderWarns() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public static class Builder {\n"
                + "    }\n"
                + "}\n");

        BuilderGenerator.Result result = generate(psiClass);

        assertNotNull(result.getWarning());
        PsiClass builder = builder(psiClass);
        assertTrue(builder.getMethods().length == 0);
    }

    public void testGeneratedAnnotationOnBuilder() {
        ensureClass("javax.annotation.processing.Generated",
                "package javax.annotation.processing;\n"
                        + "import java.lang.annotation.*;\n"
                        + "@Retention(RetentionPolicy.SOURCE)\n"
                        + "@Target({ElementType.TYPE, ElementType.METHOD})\n"
                        + "public @interface Generated {\n"
                        + "    String[] value();\n"
                        + "}\n");
        LanguageLevelProjectExtension.getInstance(getProject()).setLanguageLevel(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiClass builder = builder(psiClass);
        assertNotNull(builder.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testGeneratesToBuilder() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    private int age;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod toBuilder = findMethod(psiClass, "toBuilder", 0);
        assertNotNull(toBuilder);
        assertEquals("Builder", toBuilder.getReturnType().getPresentableText());
        assertTrue(toBuilder.getBody().getText().contains(".name(this.name)"));
        assertTrue(toBuilder.getBody().getText().contains(".age(this.age)"));
    }

    public void testRefreshUpdatesToBuilder() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");
        generate(psiClass);

        addField(psiClass, "age", "int");
        generate(psiClass);

        PsiMethod toBuilder = findMethod(psiClass, "toBuilder", 0);
        assertNotNull(toBuilder);
        assertTrue(toBuilder.getBody().getText().contains(".age(this.age)"));
    }

    public void testToBuilderCanBeDisabled() {
        JassistSettings.getInstance(getProject()).setBuilderToBuilder(false);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "toBuilder", 0));
    }

    private BuilderGenerator.Result generate(PsiClass psiClass) {
        BuilderGenerator.Result[] result = new BuilderGenerator.Result[1];
        EdtTestUtil.runInEdtAndWait(() -> result[0] = BuilderGenerator.generate(getProject(), psiClass));
        return result[0];
    }

    private void addField(PsiClass psiClass, String name, String type) {
        EdtTestUtil.runInEdtAndWait(() -> WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            PsiElementFactory factory = JavaPsiFacade.getElementFactory(getProject());
            psiClass.add(factory.createField(name, factory.createTypeFromText(type, psiClass)));
        }));
    }

    private void removeField(PsiClass psiClass, String name) {
        EdtTestUtil.runInEdtAndWait(() -> WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            PsiField field = psiClass.findFieldByName(name, false);
            if (field != null) {
                field.delete();
            }
        }));
    }

    private PsiClass configureClass(String text) {
        PsiFile file = myFixture.configureByText("User.java", text);
        return ((PsiJavaFile) file).getClasses()[0];
    }

    private static PsiClass builder(PsiClass psiClass) {
        return psiClass.findInnerClassByName("Builder", false);
    }

    private static PsiMethod findMethod(PsiClass psiClass, String name, int parameterCount) {
        if (psiClass == null) {
            return null;
        }
        for (PsiMethod method : psiClass.getMethods()) {
            if (name.equals(method.getName())
                    && method.getParameterList().getParametersCount() == parameterCount) {
                return method;
            }
        }
        return null;
    }

    private static PsiMethod findConstructor(PsiClass psiClass, int parameterCount) {
        for (PsiMethod constructor : psiClass.getConstructors()) {
            if (constructor.getParameterList().getParametersCount() == parameterCount) {
                return constructor;
            }
        }
        return null;
    }

    private static int countInnerClasses(PsiClass psiClass, String name) {
        int count = 0;
        for (PsiClass inner : psiClass.getInnerClasses()) {
            if (name.equals(inner.getName())) {
                count++;
            }
        }
        return count;
    }

    private static int countMethods(PsiClass psiClass, String name) {
        if (psiClass == null) {
            return 0;
        }
        int count = 0;
        for (PsiMethod method : psiClass.getMethods()) {
            if (name.equals(method.getName())) {
                count++;
            }
        }
        return count;
    }

    private void ensureClass(String fqn, String source) {
        if (JavaPsiFacade.getInstance(getProject())
                .findClass(fqn, GlobalSearchScope.allScope(getProject())) != null) {
            return;
        }
        myFixture.addFileToProject(fqn.replace('.', '/') + ".java", source);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            JassistSettings settings = JassistSettings.getInstance(getProject());
            settings.setAddGeneratedAnnotation(true);
            settings.setBuilderToBuilder(true);
        } finally {
            super.tearDown();
        }
    }
}
