package com.jassist.accessor;

import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.roots.LanguageLevelProjectExtension;
import com.intellij.pom.java.LanguageLevel;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiType;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.jassist.action.AddLoggerAction;
import com.jassist.action.GenerateAccessorsAction;
import com.jassist.generated.GeneratedCodeSupport;
import com.jassist.logger.LoggerSupport;
import com.jassist.settings.JassistConfigurable;
import com.jassist.settings.JassistSettings;
import com.jassist.settings.SetterStyle;

import javax.swing.JButton;
import javax.swing.JComponent;

public class AccessorGeneratorTest extends BasePlatformTestCase {

    public void testGeneratesGetterAndSetter() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    private int age;\n"
                + "}\n");

        generate(psiClass);

        assertMethod(psiClass, "getName", 0, "String");
        assertMethod(psiClass, "setName", 1, "void");
        assertMethod(psiClass, "getAge", 0, "int");
        assertMethod(psiClass, "setAge", 1, "void");
    }

    public void testFinalFieldOnlyGetsGetter() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String code;\n"
                + "}\n");

        generate(psiClass);

        assertMethod(psiClass, "getCode", 0, "String");
        assertNull(findMethod(psiClass, "setCode", 1));
    }

    public void testBooleanUsesIsPrefix() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private boolean active;\n"
                + "    private final boolean locked;\n"
                + "}\n");

        generate(psiClass);

        assertMethod(psiClass, "isActive", 0, "boolean");
        assertMethod(psiClass, "setActive", 1, "void");
        assertMethod(psiClass, "isLocked", 0, "boolean");
        assertNull(findMethod(psiClass, "setLocked", 1));
    }

    public void testStaticFieldIsIgnored() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private static String shared;\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "getShared", 0));
        assertNull(findMethod(psiClass, "setShared", 1));
        assertMethod(psiClass, "getName", 0, "String");
        assertMethod(psiClass, "setName", 1, "void");
    }

    public void testJavadocIsCopiedToAccessors() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    /** 用户名称 */\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(getter);
        assertNotNull(setter);
        assertNotNull(getter.getDocComment());
        assertNotNull(setter.getDocComment());
        assertNotNull("Setter text: " + psiClass.getText(), setter.getDocComment());
        assertTrue(getter.getDocComment().getText().contains("用户名称"));
        assertTrue(setter.getDocComment().getText().contains("用户名称"));
    }

    public void testLineCommentIsCopiedToAccessors() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    // 用户名称\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(getter);
        assertNotNull(setter);
        assertNotNull("text=" + psiClass.getText(), getter.getDocComment());
        assertNotNull(setter.getDocComment());
        assertTrue(getter.getDocComment().getText().contains("用户名称"));
        assertTrue(setter.getDocComment().getText().contains("用户名称"));
    }

    public void testRefreshUpdatesTypesButKeepsComplexBodies() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private long value;\n"
                + "    public int getValue() {\n"
                + "        return (int) value;\n"
                + "    }\n"
                + "    public void setValue(int value) {\n"
                + "        this.value = Math.max(value, 0);\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getValue", 0);
        PsiMethod setter = findMethod(psiClass, "setValue", 1);
        assertNotNull(getter);
        assertNotNull(setter);
        assertEquals(PsiType.LONG, getter.getReturnType());
        assertEquals(PsiType.LONG, setter.getParameterList().getParameters()[0].getType());
        assertTrue(getter.getBody().getText().contains("(int) value"));
        assertTrue(setter.getBody().getText().contains("Math.max"));
    }

    public void testRefreshIsIdempotent() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);
        generate(psiClass);

        assertEquals(1, countMethods(psiClass, "getName"));
        assertEquals(1, countMethods(psiClass, "setName"));
    }

    public void testDeletedFieldRemovesAccessors() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int age;\n"
                + "    public String getOldName() {\n"
                + "        return oldName;\n"
                + "    }\n"
                + "    public void setOldName(String oldName) {\n"
                + "        this.oldName = oldName;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "getOldName", 0));
        assertNull(findMethod(psiClass, "setOldName", 1));
        assertMethod(psiClass, "getAge", 0, "int");
        assertMethod(psiClass, "setAge", 1, "void");
    }

    public void testRenamedFieldReplacesAccessors() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String newName;\n"
                + "    public String getOldName() {\n"
                + "        return oldName;\n"
                + "    }\n"
                + "    public void setOldName(String oldName) {\n"
                + "        this.oldName = oldName;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "getOldName", 0));
        assertNull(findMethod(psiClass, "setOldName", 1));
        assertMethod(psiClass, "getNewName", 0, "String");
        assertMethod(psiClass, "setNewName", 1, "void");
    }

    public void testAddingFinalRemovesExistingSetter() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private final String code;\n"
                + "    public String getCode() {\n"
                + "        return code;\n"
                + "    }\n"
                + "    public void setCode(String code) {\n"
                + "        this.code = code;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertMethod(psiClass, "getCode", 0, "String");
        assertNull(findMethod(psiClass, "setCode", 1));
    }

    public void testOnlyCurrentClassIsProcessed() {
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("First.java",
                "public class First {\n"
                        + "    private String first;\n"
                        + "}\n"
                        + "class Second {\n"
                        + "    private String second;\n"
                        + "}\n");
        PsiClass first = file.getClasses()[0];
        PsiClass second = file.getClasses()[1];

        generate(first);

        assertMethod(first, "getFirst", 0, "String");
        assertMethod(first, "setFirst", 1, "void");
        assertNull(findMethod(second, "getSecond", 0));
        assertNull(findMethod(second, "setSecond", 1));
    }

    public void testComplexAccessorOfDeletedFieldIsRemoved() {
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int count;\n"
                + "    public int getScore() {\n"
                + "        return score + count;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "getScore", 0));
        assertMethod(psiClass, "getCount", 0, "int");
    }

    public void testStaticOnlyClassCannotGenerate() {
        PsiClass psiClass = configureClass("public class Constants {\n"
                + "    private static final String VALUE = \"\";\n"
                + "}\n");

        assertFalse(AccessorGenerator.canGenerate(psiClass));
    }

    public void testInterfaceCannotGenerate() {
        PsiFile file = myFixture.configureByText("Api.java",
                "public interface Api {\n"
                        + "    String NAME = \"api\";\n"
                        + "}\n");
        PsiClass psiClass = ((PsiJavaFile) file).getClasses()[0];

        assertFalse(AccessorGenerator.canGenerate(psiClass));
    }

    public void testNestedClassDoesNotAffectOuterClass() {
        PsiClass outer = configureClass("public class Outer {\n"
                + "    private String outer;\n"
                + "    static class Inner {\n"
                + "        private String inner;\n"
                + "    }\n"
                + "}\n");
        PsiClass inner = outer.getInnerClasses()[0];

        generate(inner);

        assertMethod(inner, "getInner", 0, "String");
        assertMethod(inner, "setInner", 1, "void");
        assertNull(findMethod(outer, "getOuter", 0));
        assertNull(findMethod(outer, "setOuter", 1));
    }

    public void testGeneratorActionVisibleForExactClass() {
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("Json.java",
                "public class Json {\n"
                        + "\n"
                        + "    private int a;\n"
                        + "    private boolean b;\n"
                        + "    private Boolean flag;\n"
                        + "\n"
                        + "}\n");
        PsiClass psiClass = file.getClasses()[0];
        assertTrue(AccessorGenerator.canGenerate(psiClass));

        Editor editor = myFixture.getEditor();
        int offset = file.getText().indexOf("private int a");
        editor.getCaretModel().moveToOffset(offset);
        PsiElement elementAtCaret = file.findElementAt(editor.getCaretModel().getOffset());
        PsiClass classAtCaret = com.intellij.psi.util.PsiTreeUtil.getParentOfType(elementAtCaret, PsiClass.class);
        assertNotNull("offset=" + offset + ", element=" + elementAtCaret + ", class=" + classAtCaret, classAtCaret);
        assertEquals(psiClass, classAtCaret);
        com.intellij.openapi.actionSystem.DataContext context =
                new com.intellij.openapi.actionSystem.DataContext() {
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
        com.intellij.openapi.actionSystem.Presentation presentation =
                new com.intellij.openapi.actionSystem.Presentation();
        com.intellij.openapi.actionSystem.AnActionEvent event =
                com.intellij.openapi.actionSystem.AnActionEvent.createFromDataContext("test", presentation, context);
        assertSame(file, event.getData(CommonDataKeys.PSI_FILE));
        assertSame(editor, event.getData(CommonDataKeys.EDITOR));
        new GenerateAccessorsAction().update(event);

        assertTrue("visible=" + presentation.isVisible() + ", enabled=" + presentation.isEnabled(),
                presentation.isVisible());
        assertTrue(presentation.isEnabled());
    }

    public void testAnnotationModeAddsJdk9Annotation() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        PsiAnnotation annotation = getter.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION);
        assertNotNull(annotation);
        assertTrue(annotation.findAttributeValue("value").getText().contains("jassist"));
        assertTrue(psiClass.getContainingFile().getText()
                .contains("import javax.annotation.processing.Generated;"));
    }

    public void testAnnotationModeUsesJavaxGeneratedForJava8() {
        enableAnnotationMode(LanguageLevel.JDK_1_8);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        assertNotNull(getter.getAnnotation(GeneratedCodeSupport.JDK8_ANNOTATION));
        assertNull(getter.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
        assertTrue(psiClass.getContainingFile().getText()
                .contains("import javax.annotation.Generated;"));
    }

    public void testAnnotationModeCanBeDisabled() {
        LanguageLevelProjectExtension.getInstance(getProject()).setLanguageLevel(LanguageLevel.JDK_11);
        ensureAnnotationClass(GeneratedCodeSupport.JDK9_ANNOTATION);
        JassistSettings.getInstance(getProject()).setAddGeneratedAnnotation(false);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        assertTrue(getter.getModifierList().getAnnotations().length == 0);
    }

    public void testAnnotationModeIsIdempotent() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);
        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        assertEquals(1, countAnnotations(getter, GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testAnnotatedComplexAccessorIsAuthoritative() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int count;\n"
                + "    @javax.annotation.processing.Generated(\"jassist\")\n"
                + "    public int getOldScore() {\n"
                + "        return compute();\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "getOldScore", 0));
        assertMethod(psiClass, "getCount", 0, "int");
    }

    public void testUnannotatedComplexAccessorFallsBackToStructure() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int count;\n"
                + "    public int getOldScore() {\n"
                + "        return compute();\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNotNull(findMethod(psiClass, "getOldScore", 0));
        assertMethod(psiClass, "getCount", 0, "int");
    }

    public void testExistingSimpleAccessorGetsAnnotated() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public String getName() {\n"
                + "        return name;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        assertNotNull(getter.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testComplexManualAccessorIsNotAnnotated() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public String getName() {\n"
                + "        return \"[\" + name + \"]\";\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod getter = findMethod(psiClass, "getName", 0);
        assertNotNull(getter);
        assertNull(getter.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
        assertTrue(getter.getBody().getText().contains("\"[\""));
    }

    public void testSettingsConfigurableCanBeCreated() throws Exception {
        JassistSettings settings = JassistSettings.getInstance(getProject());
        assertTrue(settings.isAddGeneratedAnnotation());

        JassistConfigurable configurable = new JassistConfigurable(getProject());
        assertNotNull(configurable.createComponent());
        configurable.reset();
        configurable.apply();
        assertTrue(settings.isAddGeneratedAnnotation());
        configurable.disposeUIResources();
    }

    public void testRestoreDefaultsButtonResetsConfig() throws Exception {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setAddGeneratedAnnotation(false);
        settings.setStaticLogger(false);
        settings.setLoggerVariableName("customLog");
        settings.setConstructorNullCheck(false);
        settings.setSetterStyle(SetterStyle.FLUENT);
        settings.setBuilderToBuilder(false);

        JassistConfigurable configurable = new JassistConfigurable(getProject());
        JComponent component = configurable.createComponent();
        configurable.reset();

        JButton restoreButton = findButton(component, "恢复默认值");
        assertNotNull(restoreButton);
        restoreButton.doClick();

        // 恢复默认值只改界面，未点击应用/确定前不持久化
        assertFalse(settings.isAddGeneratedAnnotation());
        assertFalse(settings.isStaticLogger());
        assertEquals("customLog", settings.getLoggerVariableName());
        assertFalse(settings.isConstructorNullCheck());
        assertEquals(SetterStyle.FLUENT, settings.getSetterStyle());
        assertFalse(settings.isBuilderToBuilder());

        configurable.apply();

        assertTrue(settings.isAddGeneratedAnnotation());
        assertTrue(settings.isStaticLogger());
        assertEquals("", settings.getLoggerVariableName());
        assertTrue(settings.isConstructorNullCheck());
        assertEquals(SetterStyle.STANDARD, settings.getSetterStyle());
        assertTrue(settings.isBuilderToBuilder());
        assertEquals(JassistSettings.DEFAULT_LOGGER_TYPE, settings.getLoggerType());
        configurable.disposeUIResources();
    }

    public void testOtherGeneratedAnnotationIsNotTreatedAsJassist() {
        enableAnnotationMode(LanguageLevel.JDK_11);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int count;\n"
                + "    @javax.annotation.processing.Generated(\"other\")\n"
                + "    public int getOldScore() {\n"
                + "        return compute();\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod oldMethod = findMethod(psiClass, "getOldScore", 0);
        assertNotNull(oldMethod);
        assertFalse(GeneratedCodeSupport.isMarkedGenerated(oldMethod));
        assertMethod(psiClass, "getCount", 0, "int");
        assertNotNull(findMethod(psiClass, "getCount", 0)
                .getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testLoggerSettingsDefaults() {
        JassistSettings settings = JassistSettings.getInstance(getProject());
        assertTrue(settings.isStaticLogger());
        assertEquals(JassistSettings.DEFAULT_LOGGER_TYPE, settings.getLoggerType());
        assertEquals("", settings.getLoggerVariableName());
    }

    public void testAddStaticLoggerVariable() {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setStaticLogger(true);
        settings.setLoggerVariableName("");
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private int age;\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        PsiField field = psiClass.findFieldByName("LOG", false);
        assertNotNull(field);
        assertTrue(field.hasModifierProperty(PsiModifier.PRIVATE));
        assertTrue(field.hasModifierProperty(PsiModifier.STATIC));
        assertTrue(field.hasModifierProperty(PsiModifier.FINAL));
        assertEquals("org.slf4j.Logger", resolveTypeFqn(field));
        assertTrue(field.getInitializer() != null);
        assertTrue(field.getInitializer().getText().contains("LoggerFactory.getLogger(User.class)"));
        assertTrue(psiClass.getContainingFile().getText().contains("import org.slf4j.Logger;"));
        assertTrue(psiClass.getContainingFile().getText().contains("import org.slf4j.LoggerFactory;"));
    }

    public void testAddInstanceLoggerVariable() {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setStaticLogger(false);
        settings.setLoggerVariableName("");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        PsiField field = psiClass.findFieldByName("log", false);
        assertNotNull(field);
        assertTrue(field.hasModifierProperty(PsiModifier.PRIVATE));
        assertFalse(field.hasModifierProperty(PsiModifier.STATIC));
        assertTrue(field.hasModifierProperty(PsiModifier.FINAL));
        assertTrue(field.getInitializer().getText().contains("LoggerFactory.getLogger(User.class)"));
    }

    public void testAddLoggerUsesCustomVariableName() {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setStaticLogger(true);
        settings.setLoggerVariableName("logger");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        assertNotNull(psiClass.findFieldByName("logger", false));
        assertNull(psiClass.findFieldByName("LOG", false));
    }

    public void testAddLoggerUsesCustomQualifiedType() {
        ensureClass("com.example.CustomLogger",
                "package com.example;\n"
                        + "public class CustomLogger {\n"
                        + "    public static CustomLogger getLogger(Class<?> clazz) {\n"
                        + "        return new CustomLogger();\n"
                        + "    }\n"
                        + "}\n");
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setLoggerType("com.example.CustomLogger");
        settings.setStaticLogger(true);
        settings.setLoggerVariableName("");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        PsiField field = psiClass.findFieldByName("LOG", false);
        assertNotNull(field);
        assertEquals("com.example.CustomLogger", resolveTypeFqn(field));
        assertTrue(field.getInitializer().getText(),
                field.getInitializer().getText().contains("CustomLogger.getLogger(User.class)"));
    }

    public void testDuplicateLoggerIsNotAddedTwice() {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setLoggerVariableName("");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));
        assertFalse(addLogger(psiClass));

        int count = 0;
        for (PsiField field : psiClass.getFields()) {
            if ("LOG".equals(field.getName())) {
                count++;
            }
        }
        assertEquals(1, count);
    }

    public void testLoggerFieldGetsGeneratedAnnotation() {
        ensureSlf4j();
        enableAnnotationMode(LanguageLevel.JDK_11);
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setStaticLogger(true);
        settings.setLoggerVariableName("");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        PsiField field = psiClass.findFieldByName("LOG", false);
        assertNotNull(field);
        assertNotNull(field.getAnnotation(GeneratedCodeSupport.JDK9_ANNOTATION));
    }

    public void testAddLoggerActionVisibleForClass() {
        ensureSlf4j();
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("Json.java",
                "public class Json {\n"
                        + "    private int a;\n"
                        + "}\n");
        Editor editor = myFixture.getEditor();
        editor.getCaretModel().moveToOffset(file.getText().indexOf("private int a"));
        com.intellij.openapi.actionSystem.DataContext context =
                new com.intellij.openapi.actionSystem.DataContext() {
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
        com.intellij.openapi.actionSystem.Presentation presentation =
                new com.intellij.openapi.actionSystem.Presentation();
        com.intellij.openapi.actionSystem.AnActionEvent event =
                com.intellij.openapi.actionSystem.AnActionEvent.createFromDataContext(
                        "test", presentation, context);
        new AddLoggerAction().update(event);

        assertTrue("visible=" + presentation.isVisible() + ", enabled=" + presentation.isEnabled(),
                presentation.isVisible());
        assertTrue(presentation.isEnabled());
    }

    public void testInvalidLoggerVariableNameFallsBackToDefault() {
        ensureSlf4j();
        JassistSettings settings = JassistSettings.getInstance(getProject());
        settings.setStaticLogger(true);
        settings.setLoggerVariableName("1 bad name");
        PsiClass psiClass = configureClass("public class User {\n"
                + "}\n");

        assertTrue(addLogger(psiClass));

        assertNotNull(psiClass.findFieldByName("LOG", false));
        assertNull(psiClass.findFieldByName("1 bad name", false));
    }

    private boolean addLogger(PsiClass psiClass) {
        boolean[] result = new boolean[1];
        EdtTestUtil.runInEdtAndWait(() -> result[0] = LoggerSupport.addLogger(getProject(), psiClass));
        return result[0];
    }

    private String resolveTypeFqn(PsiField field) {
        assertTrue(field.getType() instanceof com.intellij.psi.PsiClassType);
        com.intellij.psi.PsiClass resolved =
                ((com.intellij.psi.PsiClassType) field.getType()).resolve();
        assertNotNull(resolved);
        return resolved.getQualifiedName();
    }

    private void ensureSlf4j() {
        ensureClass("org.slf4j.Logger",
                "package org.slf4j;\n"
                        + "public interface Logger {\n"
                        + "}\n");
        ensureClass("org.slf4j.LoggerFactory",
                "package org.slf4j;\n"
                        + "public class LoggerFactory {\n"
                        + "    public static Logger getLogger(Class<?> clazz) {\n"
                        + "        return null;\n"
                        + "    }\n"
                        + "}\n");
    }

    private void ensureClass(String fqn, String source) {
        if (JavaPsiFacade.getInstance(getProject())
                .findClass(fqn, GlobalSearchScope.allScope(getProject())) != null) {
            return;
        }
        myFixture.addFileToProject(fqn.replace('.', '/') + ".java", source);
    }

    private void enableAnnotationMode(LanguageLevel languageLevel) {
        JassistSettings.getInstance(getProject()).setAddGeneratedAnnotation(true);
        LanguageLevelProjectExtension.getInstance(getProject()).setLanguageLevel(languageLevel);
        ensureAnnotationClass(languageLevel.isAtLeast(LanguageLevel.JDK_1_9)
                ? GeneratedCodeSupport.JDK9_ANNOTATION
                : GeneratedCodeSupport.JDK8_ANNOTATION);
    }

    private void ensureAnnotationClass(String fqn) {
        if (JavaPsiFacade.getInstance(getProject())
                .findClass(fqn, GlobalSearchScope.allScope(getProject())) != null) {
            return;
        }
        int lastDot = fqn.lastIndexOf('.');
        String packageName = fqn.substring(0, lastDot);
        String simpleName = fqn.substring(lastDot + 1);
        myFixture.addFileToProject(
                fqn.replace('.', '/') + ".java",
                "package " + packageName + ";\n"
                        + "import java.lang.annotation.*;\n"
                        + "@Retention(RetentionPolicy.SOURCE)\n"
                        + "@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, "
                        + "ElementType.FIELD, ElementType.PARAMETER})\n"
                        + "public @interface " + simpleName + " {\n"
                        + "    String[] value();\n"
                        + "    String date() default \"\";\n"
                        + "    String comments() default \"\";\n"
                        + "}\n");
    }

    private static int countAnnotations(PsiMethod method, String fqn) {
        int count = 0;
        for (PsiAnnotation annotation : method.getModifierList().getAnnotations()) {
            if (fqn.equals(annotation.getQualifiedName())) {
                count++;
            }
        }
        return count;
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            JassistSettings settings = JassistSettings.getInstance(getProject());
            settings.setAddGeneratedAnnotation(true);
            settings.setStaticLogger(true);
            settings.setLoggerType(JassistSettings.DEFAULT_LOGGER_TYPE);
            settings.setLoggerVariableName("");
            settings.setConstructorNullCheck(true);
            settings.setSetterStyle(SetterStyle.STANDARD);
            settings.setBuilderToBuilder(true);
        } finally {
            super.tearDown();
        }
    }

    public void testChainedSetter() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.CHAINED);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
        assertTrue(setter.getBody().getText().contains("return this;"));
    }

    public void testFluentSetter() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.FLUENT);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "setName", 1));
        PsiMethod setter = findMethod(psiClass, "name", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
        assertTrue(setter.getBody().getText().contains("return this;"));
        assertMethod(psiClass, "getName", 0, "String");
    }

    public void testConvertStandardSetterToChained() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.CHAINED);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public void setName(String name) {\n"
                + "        this.name = name;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
        assertTrue(setter.getBody().getText().contains("return this;"));
        assertEquals(1, countMethods(psiClass, "setName"));
    }

    public void testConvertStandardSetterToFluent() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.FLUENT);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public void setName(String name) {\n"
                + "        this.name = name;\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        assertNull(findMethod(psiClass, "setName", 1));
        PsiMethod setter = findMethod(psiClass, "name", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
        assertTrue(setter.getBody().getText().contains("return this;"));
    }

    public void testComplexSetterIsNotConverted() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.CHAINED);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "    public void setName(String name) {\n"
                + "        if (name == null) {\n"
                + "            throw new IllegalArgumentException(\"name\");\n"
                + "        }\n"
                + "        this.name = name.trim();\n"
                + "    }\n"
                + "}\n");

        generate(psiClass);

        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(setter);
        assertEquals("void", setter.getReturnType().getPresentableText());
        assertFalse(setter.getBody().getText().contains("return this;"));
        assertTrue(setter.getBody().getText().contains("name.trim()"));
    }

    public void testBooleanFluentSetter() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.FLUENT);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private boolean active;\n"
                + "}\n");

        generate(psiClass);

        assertMethod(psiClass, "isActive", 0, "boolean");
        PsiMethod setter = findMethod(psiClass, "active", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
        assertNull(findMethod(psiClass, "setActive", 1));
    }

    public void testChainedSetterIdempotent() {
        JassistSettings.getInstance(getProject()).setSetterStyle(SetterStyle.CHAINED);
        PsiClass psiClass = configureClass("public class User {\n"
                + "    private String name;\n"
                + "}\n");

        generate(psiClass);
        generate(psiClass);

        assertEquals(1, countMethods(psiClass, "setName"));
        PsiMethod setter = findMethod(psiClass, "setName", 1);
        assertNotNull(setter);
        assertEquals("User", setter.getReturnType().getPresentableText());
    }

    private PsiClass configureClass(String text) {        PsiFile file = myFixture.configureByText("User.java", text);
        return ((PsiJavaFile) file).getClasses()[0];
    }

    private void generate(PsiClass psiClass) {
        EdtTestUtil.runInEdtAndWait(() -> AccessorGenerator.generate(getProject(), psiClass));
    }

    private static PsiMethod findMethod(PsiClass psiClass, String name, int parameterCount) {
        for (PsiMethod method : psiClass.getMethods()) {
            if (name.equals(method.getName())
                    && method.getParameterList().getParametersCount() == parameterCount) {
                return method;
            }
        }
        return null;
    }

    private static int countMethods(PsiClass psiClass, String name) {
        int count = 0;
        for (PsiMethod method : psiClass.getMethods()) {
            if (name.equals(method.getName())) {
                count++;
            }
        }
        return count;
    }

    private static JButton findButton(java.awt.Component component, String text) {
        if (component instanceof JButton) {
            JButton button = (JButton) component;
            if (text.equals(button.getText())) {
                return button;
            }
        }
        if (component instanceof java.awt.Container) {
            for (java.awt.Component child : ((java.awt.Container) component).getComponents()) {
                JButton found = findButton(child, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void assertMethod(PsiClass psiClass, String name, int parameterCount, String returnType) {
        PsiMethod method = findMethod(psiClass, name, parameterCount);
        assertNotNull("Missing method: " + name, method);
        assertNotNull(method.getReturnType());
        assertEquals(returnType, method.getReturnType().getPresentableText());
    }
}


