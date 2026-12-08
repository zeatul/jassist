package com.jassist.constructor;

import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.roots.LanguageLevelProjectExtension;
import com.intellij.pom.java.LanguageLevel;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiType;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.jassist.action.AddConstructorAction;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.settings.JassistSettings;

public class ConstructorGeneratorTest extends BasePlatformTestCase {

    public void testGeneratesRequiredFieldsConstructor() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private final int age;\n"
                + "    private String note;\n"
                + "}\n");

        ConstructorGenerator.Result result = generate(psiClass);

        assertTrue(result.isChanged());
        PsiMethod constructor = findConstructor(psiClass, 2);
        assertNotNull(constructor);
        PsiParameter[] parameters = constructor.getParameterList().getParameters();
        assertEquals("name", parameters[0].getName());
        assertEquals("age", parameters[1].getName());
        assertEquals("String", parameters[0].getType().getPresentableText());
        assertEquals("int", parameters[1].getType().getPresentableText());
        assertTrue(constructor.getBody().getText().contains("this.name = name;"));
        assertTrue(constructor.getBody().getText().contains("this.age = age;"));
    }

    public void testFinalFieldWithInitializerIsExcluded() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String code = \"x\";\n"
                + "    private final String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertEquals("name", constructor.getParameterList().getParameters()[0].getName());
    }

    public void testNonNullFieldWithoutInitializerIsIncluded() {
        ensureClass("javax.annotation.Nonnull",
                "package javax.annotation;\n"
                        + "import java.lang.annotation.*;\n"
                        + "@Retention(RetentionPolicy.SOURCE)\n"
                        + "@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.METHOD})\n"
                        + "public @interface Nonnull {}\n");
        PsiClass psiClass = configureClass("public class User {\n"
                + "    @javax.annotation.Nonnull\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertTrue(constructor.getBody().getText()
                .contains("Objects.requireNonNull(name, \"name\")"));
    }

    public void testNullCheckCanBeDisabled() {
        ensureClass("javax.annotation.Nonnull",
                "package javax.annotation;\n"
                        + "import java.lang.annotation.*;\n"
                        + "@Retention(RetentionPolicy.SOURCE)\n"
                        + "@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.METHOD})\n"
                        + "public @interface Nonnull {}\n");
        JassistSettings.getInstance(getProject()).setConstructorNullCheck(false);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    @javax.annotation.Nonnull\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertTrue(constructor.getBody().getText().contains("this.name = name;"));
        assertFalse(constructor.getBody().getText().contains("requireNonNull"));
    }

    public void testRefreshPreservesOrderAndAppendsNewField() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private final int age;\n"
                + "    private final String email;\n"
                + "    public User(String name, int age) {\n"
                + "        this.name = name;\n"
                + "        this.age = age;\n"
                + "    }\n"
                + "}\n");

        ConstructorGenerator.Result result = generate(psiClass);

        assertTrue(result.isChanged());
        assertTrue(result.isSignatureChanged());
        PsiMethod constructor = findConstructor(psiClass, 3);
        assertNotNull(constructor);
        PsiParameter[] parameters = constructor.getParameterList().getParameters();
        assertEquals("name", parameters[0].getName());
        assertEquals("age", parameters[1].getName());
        assertEquals("email", parameters[2].getName());
        assertTrue(constructor.getBody().getText().contains("this.email = email;"));
    }

    public void testComplexConstructorBodyIsPreserved() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private final int age;\n"
                + "    public User(String name) {\n"
                + "        if (name == null) {\n"
                + "            throw new IllegalArgumentException(\"name\");\n"
                + "        }\n"
                + "        this.name = name.trim();\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 2);
        assertNotNull(constructor);
        assertTrue(constructor.getBody().getText().contains("name.trim()"));
        assertTrue(constructor.getBody().getText().contains("IllegalArgumentException"));
        assertTrue(constructor.getBody().getText().contains("this.age = age;"));
    }

    public void testComplexBodyRemovesDeletedFieldAssignment() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    public User(String name, int age) {\n"
                + "        if (name == null) {\n"
                + "            throw new IllegalArgumentException(\"name\");\n"
                + "        }\n"
                + "        this.name = name;\n"
                + "        this.age = age;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertTrue(constructor.getBody().getText().contains("IllegalArgumentException"));
        assertFalse(constructor.getBody().getText().contains("this.age = age;"));
    }

    public void testConstructorGetsGeneratedAnnotation() {
        ensureClass("javax.annotation.processing.Generated",
                "package javax.annotation.processing;\n"
                        + "import java.lang.annotation.*;\n"
                        + "@Retention(RetentionPolicy.SOURCE)\n"
                        + "@Target({ElementType.CONSTRUCTOR, ElementType.METHOD})\n"
                        + "public @interface Generated {\n"
                        + "    String[] value();\n"
                        + "}\n");
        LanguageLevelProjectExtension.getInstance(getProject()).setLanguageLevel(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertNotNull(constructor.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testIdempotent() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "}\n");

        generate(psiClass);
        generate(psiClass);

        int count = 0;
        for (PsiMethod method : psiClass.getConstructors()) {
            if (method.getParameterList().getParametersCount() == 1) {
                count++;
            }
        }
        assertEquals(1, count);
    }

    public void testNoRequiredFieldsCannotGenerate() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        assertFalse(ConstructorGenerator.canGenerate(psiClass));
    }

    public void testSuperclassWithNoArgDoesNotNeedExplicitSuper() {
        ensureClass("com.example.Base",
                "package com.example;\n"
                        + "public class Base {\n"
                        + "    public Base() {}\n"
                        + "}\n");
        PsiClass psiClass = configureClass("public class User extends com.example.Base {\n"
                + "    private final String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertFalse(constructor.getBody().getText().contains("super("));
    }

    public void testUniqueSuperclassConstructorIsAutoMatched() {
        ensureClass("com.example.Base",
                "package com.example;\n"
                        + "public class Base {\n"
                        + "    public Base(String name) {}\n"
                        + "}\n");
        PsiClass psiClass = configureClass("public class User extends com.example.Base {\n"
                + "    private final String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod constructor = findConstructor(psiClass, 1);
        assertNotNull(constructor);
        assertTrue(constructor.getBody().getText().contains("super(name);"));
    }

    public void testAmbiguousSuperclassConstructorReportsWarning() {
        ensureClass("com.example.Base",
                "package com.example;\n"
                        + "public class Base {\n"
                        + "    public Base(String name, int age) {}\n"
                        + "    public Base(String name, long age) {}\n"
                        + "}\n");
        PsiClass psiClass = configureClass("public class User extends com.example.Base {\n"
                + "    private final String name;\n"
                + "    private final int age;\n"
                + "}\n");

        ConstructorGenerator.Result result = generate(psiClass);

        assertNotNull("warning=" + result.getWarning() + ", super=" + psiClass.getSuperClass()
                + ", text=" + psiClass.getText(), result.getWarning());
        assertNull(findConstructor(psiClass, 2));
    }

    public void testSignatureChangeReportsCallSites() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String name;\n"
                + "    private final int age;\n"
                + "    public User(String name) {\n"
                + "        this.name = name;\n"
                + "    }\n"
                + "}\n");
        myFixture.addFileToProject("Caller.java",
                "public class Caller {\n"
                        + "    public void call() {\n"
                        + "        new User(\"a\");\n"
                        + "    }\n"
                        + "}\n");

        ConstructorGenerator.Result result = generate(psiClass);

        assertTrue(result.isSignatureChanged());
        assertTrue(result.getCallSiteCount() > 0);
        assertTrue(result.getCallSiteFiles().contains("Caller.java"));
    }

    public void testConstructorActionVisibleAndEnabled() {
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("Json.java",
                "public class Json {\n"
                        + "    private final String name;\n"
                        + "}\n");
        Editor editor = myFixture.getEditor();
        editor.getCaretModel().moveToOffset(file.getText().indexOf("private final String name"));
        com.intellij.openapi.actionSystem.Presentation presentation =
                new com.intellij.openapi.actionSystem.Presentation();
        com.intellij.openapi.actionSystem.AnActionEvent event =
                com.intellij.openapi.actionSystem.AnActionEvent.createFromDataContext(
                        "test", presentation, dataContext(file, editor));
        new AddConstructorAction().update(event);

        assertTrue(presentation.isVisible());
        assertTrue(presentation.isEnabled());
    }

    public void testConstructorActionDisabledWithoutRequiredFields() {
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("Json.java",
                "public class Json {\n"
                        + "    private String name;\n"
                        + "}\n");
        Editor editor = myFixture.getEditor();
        editor.getCaretModel().moveToOffset(file.getText().indexOf("private String name"));
        com.intellij.openapi.actionSystem.Presentation presentation =
                new com.intellij.openapi.actionSystem.Presentation();
        com.intellij.openapi.actionSystem.AnActionEvent event =
                com.intellij.openapi.actionSystem.AnActionEvent.createFromDataContext(
                        "test", presentation, dataContext(file, editor));
        new AddConstructorAction().update(event);

        assertTrue(presentation.isVisible());
        assertFalse(presentation.isEnabled());
    }

    private com.intellij.openapi.actionSystem.DataContext dataContext(
            PsiJavaFile file, Editor editor) {
        return new com.intellij.openapi.actionSystem.DataContext() {
            @Override
            public Object getData(@org.jetbrains.annotations.NotNull String dataId) {
                if (CommonDataKeys.PSI_FILE.getName().equals(dataId)) {
                    return file;
                }
                if (CommonDataKeys.EDITOR.getName().equals(dataId)) {
                    return editor;
                }
                if (CommonDataKeys.PROJECT.getName().equals(dataId)) {
                    return getProject();
                }
                return null;
            }
        };
    }

    private ConstructorGenerator.Result generate(PsiClass psiClass) {
        ConstructorGenerator.Result[] result = new ConstructorGenerator.Result[1];
        EdtTestUtil.runInEdtAndWait(() -> result[0] = ConstructorGenerator.generate(getProject(), psiClass));
        return result[0];
    }

    private PsiClass configureClass(String text) {
        PsiFile file = myFixture.configureByText("User.java", text);
        return ((PsiJavaFile) file).getClasses()[0];
    }

    private void ensureClass(String fqn, String source) {
        if (JavaPsiFacade.getInstance(getProject())
                .findClass(fqn, GlobalSearchScope.allScope(getProject())) != null) {
            return;
        }
        myFixture.addFileToProject(fqn.replace('.', '/') + ".java", source);
    }

    private static PsiMethod findConstructor(PsiClass psiClass, int parameterCount) {
        for (PsiMethod constructor : psiClass.getConstructors()) {
            if (constructor.getParameterList().getParametersCount() == parameterCount) {
                return constructor;
            }
        }
        return null;
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            JassistSettings settings = JassistSettings.getInstance(getProject());
            settings.setConstructorNullCheck(true);
            settings.setAddGeneratedAnnotation(true);
        } finally {
            super.tearDown();
        }
    }
}
