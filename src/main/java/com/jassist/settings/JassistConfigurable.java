package com.jassist.settings;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.project.Project;
import com.intellij.ui.JBColor;
import com.intellij.ui.TitledSeparator;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.jassist.logger.LoggerSupport;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Settings > Tools > Jassist。
 */
public class JassistConfigurable implements Configurable {

    private final Project project;

    private JBCheckBox addGeneratedAnnotationCheckBox;
    private JComboBox<SetterStyle> setterStyleComboBox;
    private JBCheckBox staticLoggerCheckBox;
    private JBTextField variableNameField;
    private JBLabel variableNameHint;
    private JBLabel availabilityLabel;
    private final Map<LoggerSupport.BuiltInType, JRadioButton> loggerTypeButtons = new LinkedHashMap<>();
    private ButtonGroup loggerGroup;
    private JRadioButton customTypeRadio;
    private JBTextField customTypeField;
    private JBCheckBox constructorNullCheckCheckBox;
    private JBCheckBox builderToBuilderCheckBox;

    public JassistConfigurable(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public @Nls String getDisplayName() {
        return "Jassist";
    }

    @Override
    public @Nullable JComponent createComponent() {
        addGeneratedAnnotationCheckBox = new JBCheckBox(
                "为生成的代码添加 @Generated 注解，并使用注解识别生成代码");
        JBLabel annotationHint = new JBLabel(
                "<html>Java 8 使用 javax.annotation.Generated；Java 9+ 使用 "
                        + "javax.annotation.processing.Generated。<br>"
                        + "关闭时使用方法结构自动识别，不添加注解。</html>");
        setterStyleComboBox = new JComboBox<>(SetterStyle.values());

        staticLoggerCheckBox = new JBCheckBox("static 日志变量");
        staticLoggerCheckBox.addActionListener(e -> updateVariableNameHint());

        variableNameField = new JBTextField();
        variableNameHint = new JBLabel();
        variableNameField.getDocument().addDocumentListener(new DocumentAdapter() {
            @Override
            protected void changed() {
                updateVariableNameHint();
            }
        });

        ButtonGroup loggerGroup = new ButtonGroup();
        this.loggerGroup = loggerGroup;
        FormBuilder builder = FormBuilder.createFormBuilder()
                .addComponent(new TitledSeparator("生成访问器"))
                .addComponent(addGeneratedAnnotationCheckBox)
                .addComponent(annotationHint)
                .addLabeledComponent("Setter 风格：", setterStyleComboBox)
                .addComponent(new JBLabel(
                        "<html>标准：void setXxx；链式：setXxx 返回 this；Fluent：xxx 返回 this。<br>"
                                + "刷新时会转换简单 setter，复杂/重写 setter 保持原样。</html>"))
                .addVerticalGap(8)
                .addComponent(new TitledSeparator("日志变量"))
                .addComponent(staticLoggerCheckBox)
                .addLabeledComponent("变量名：", variableNameField)
                .addComponent(variableNameHint);

        for (LoggerSupport.BuiltInType type : LoggerSupport.BuiltInType.values()) {
            JRadioButton radioButton = new JRadioButton(
                    type.getDisplayName() + "  (" + type.getTypeFqn() + ")");
            radioButton.addActionListener(e -> updateCustomTypeState());
            loggerGroup.add(radioButton);
            loggerTypeButtons.put(type, radioButton);
            builder.addComponent(radioButton);
        }

        customTypeRadio = new JRadioButton("自定义 qualified name：");
        customTypeRadio.addActionListener(e -> updateCustomTypeState());
        loggerGroup.add(customTypeRadio);
        customTypeField = new JBTextField();
        customTypeField.getDocument().addDocumentListener(new DocumentAdapter() {
            @Override
            protected void changed() {
                updateAvailabilityLabel();
                updateCustomTypeState();
            }
        });

        JPanel customPanel = new JPanel(new BorderLayout(4, 0));
        customPanel.add(customTypeRadio, BorderLayout.WEST);
        customPanel.add(customTypeField, BorderLayout.CENTER);
        builder.addComponent(customPanel);

        availabilityLabel = new JBLabel();
        availabilityLabel.setForeground(JBColor.RED);
        builder.addComponent(availabilityLabel);

        constructorNullCheckCheckBox = new JBCheckBox(
                "为带非空注解的字段生成空值检查（Objects.requireNonNull）");
        builder.addVerticalGap(8)
                .addComponent(new TitledSeparator("构造器"))
                .addComponent(constructorNullCheckCheckBox)
                .addComponent(new JBLabel(
                        "<html>仅生成必需字段构造器：final 且无初始值的字段，以及带非空注解且无初始值的字段。<br>"
                                + "参数顺序保留已有构造器，新字段追加到末尾。</html>"));

        builderToBuilderCheckBox = new JBCheckBox("生成 toBuilder()");
        builder.addVerticalGap(8)
                .addComponent(new TitledSeparator("Builder"))
                .addComponent(builderToBuilderCheckBox);

        JButton restoreDefaultsButton = new JButton("恢复默认值");
        restoreDefaultsButton.setToolTipText("将本页配置恢复为默认值，点击“应用”或“确定”后生效");
        restoreDefaultsButton.addActionListener(e -> restoreDefaults());
        JPanel actionsPanel = new JPanel(new BorderLayout());
        actionsPanel.add(restoreDefaultsButton, BorderLayout.EAST);
        builder.addComponent(actionsPanel);

        builder.addComponentFillVertically(new JPanel(), 0);

        JPanel panel = builder.getPanel();
        panel.setBorder(JBUI.Borders.empty(8));
        return panel;
    }

    @Override
    public boolean isModified() {
        JassistSettings settings = JassistSettings.getInstance(project);
        if (addGeneratedAnnotationCheckBox != null
                && addGeneratedAnnotationCheckBox.isSelected() != settings.isAddGeneratedAnnotation()) {
            return true;
        }
        if (staticLoggerCheckBox != null
                && staticLoggerCheckBox.isSelected() != settings.isStaticLogger()) {
            return true;
        }
        if (variableNameField != null
                && !normalize(variableNameField.getText()).equals(normalize(settings.getLoggerVariableName()))) {
            return true;
        }
        if (constructorNullCheckCheckBox != null
                && constructorNullCheckCheckBox.isSelected() != settings.isConstructorNullCheck()) {
            return true;
        }
        if (setterStyleComboBox != null
                && setterStyleComboBox.getSelectedItem() != settings.getSetterStyle()) {
            return true;
        }
        if (builderToBuilderCheckBox != null
                && builderToBuilderCheckBox.isSelected() != settings.isBuilderToBuilder()) {
            return true;
        }
        return !Objects.equals(selectedLoggerType(), settings.getLoggerType());
    }

    @Override
    public void apply() throws ConfigurationException {
        JassistSettings settings = JassistSettings.getInstance(project);
        if (addGeneratedAnnotationCheckBox != null) {
            settings.setAddGeneratedAnnotation(addGeneratedAnnotationCheckBox.isSelected());
        }
        if (staticLoggerCheckBox != null) {
            settings.setStaticLogger(staticLoggerCheckBox.isSelected());
        }
        if (variableNameField != null) {
            settings.setLoggerVariableName(normalize(variableNameField.getText()));
        }
        if (constructorNullCheckCheckBox != null) {
            settings.setConstructorNullCheck(constructorNullCheckCheckBox.isSelected());
        }
        if (setterStyleComboBox != null
                && setterStyleComboBox.getSelectedItem() instanceof SetterStyle style) {
            settings.setSetterStyle(style);
        }
        if (builderToBuilderCheckBox != null) {
            settings.setBuilderToBuilder(builderToBuilderCheckBox.isSelected());
        }
        String selectedType = selectedLoggerType();
        if (!selectedType.isBlank()) {
            settings.setLoggerType(selectedType);
        }
    }

    @Override
    public void reset() {
        JassistSettings settings = JassistSettings.getInstance(project);
        if (addGeneratedAnnotationCheckBox != null) {
            addGeneratedAnnotationCheckBox.setSelected(settings.isAddGeneratedAnnotation());
        }
        if (staticLoggerCheckBox != null) {
            staticLoggerCheckBox.setSelected(settings.isStaticLogger());
        }
        if (variableNameField != null) {
            variableNameField.setText(settings.getLoggerVariableName());
        }
        if (constructorNullCheckCheckBox != null) {
            constructorNullCheckCheckBox.setSelected(settings.isConstructorNullCheck());
        }
        if (setterStyleComboBox != null) {
            setterStyleComboBox.setSelectedItem(settings.getSetterStyle());
        }
        if (builderToBuilderCheckBox != null) {
            builderToBuilderCheckBox.setSelected(settings.isBuilderToBuilder());
        }

        updateAvailableTypes();
        String selectedType = settings.getLoggerType();
        LoggerSupport.BuiltInType selectedBuiltIn = findBuiltIn(selectedType);
        if (selectedBuiltIn != null && loggerTypeButtons.get(selectedBuiltIn).isEnabled()) {
            loggerTypeButtons.get(selectedBuiltIn).setSelected(true);
            customTypeField.setText("");
        } else if (selectedBuiltIn == null) {
            customTypeRadio.setSelected(true);
            customTypeField.setText(selectedType);
        } else {
            selectFirstAvailableBuiltIn();
        }
        updateVariableNameHint();
        updateCustomTypeState();
        updateAvailabilityLabel();
    }

    @Override
    public void disposeUIResources() {
        addGeneratedAnnotationCheckBox = null;
        setterStyleComboBox = null;
        staticLoggerCheckBox = null;
        variableNameField = null;
        variableNameHint = null;
        availabilityLabel = null;
        loggerTypeButtons.clear();
        loggerGroup = null;
        customTypeRadio = null;
        customTypeField = null;
        constructorNullCheckCheckBox = null;
        builderToBuilderCheckBox = null;
    }

    /**
     * 把设置页控件恢复为默认值。仅修改界面，需用户点击“应用”或“确定”后才持久化。
     */
    private void restoreDefaults() {
        if (addGeneratedAnnotationCheckBox != null) {
            addGeneratedAnnotationCheckBox.setSelected(true);
        }
        if (staticLoggerCheckBox != null) {
            staticLoggerCheckBox.setSelected(true);
        }
        if (variableNameField != null) {
            variableNameField.setText("");
        }
        if (customTypeField != null) {
            customTypeField.setText("");
        }
        if (constructorNullCheckCheckBox != null) {
            constructorNullCheckCheckBox.setSelected(true);
        }
        if (setterStyleComboBox != null) {
            setterStyleComboBox.setSelectedItem(SetterStyle.STANDARD);
        }
        if (builderToBuilderCheckBox != null) {
            builderToBuilderCheckBox.setSelected(true);
        }

        updateAvailableTypes();
        selectDefaultLoggerType();
        updateVariableNameHint();
        updateCustomTypeState();
        updateAvailabilityLabel();
    }

    private void selectDefaultLoggerType() {
        LoggerSupport.BuiltInType defaultType = findBuiltIn(JassistSettings.DEFAULT_LOGGER_TYPE);
        if (defaultType != null) {
            JRadioButton defaultButton = loggerTypeButtons.get(defaultType);
            if (defaultButton != null && defaultButton.isEnabled()) {
                defaultButton.setSelected(true);
                if (customTypeField != null) {
                    customTypeField.setText("");
                }
                return;
            }
        }
        selectFirstAvailableBuiltIn();
    }

    private void updateAvailableTypes() {
        for (Map.Entry<LoggerSupport.BuiltInType, JRadioButton> entry : loggerTypeButtons.entrySet()) {
            LoggerSupport.BuiltInType type = entry.getKey();
            JRadioButton button = entry.getValue();
            boolean available = type.isAvailable(project);
            button.setEnabled(available);
            button.setText(type.getDisplayName() + "  (" + type.getTypeFqn() + ")"
                    + (available ? "" : "  — 未找到依赖"));
        }
    }

    private void selectFirstAvailableBuiltIn() {
        for (Map.Entry<LoggerSupport.BuiltInType, JRadioButton> entry : loggerTypeButtons.entrySet()) {
            if (entry.getValue().isEnabled()) {
                entry.getValue().setSelected(true);
                customTypeField.setText("");
                return;
            }
        }
        customTypeRadio.setSelected(true);
    }

    private void updateVariableNameHint() {
        if (variableNameHint == null || staticLoggerCheckBox == null) {
            return;
        }
        String defaultName = LoggerSupport.defaultVariableName(staticLoggerCheckBox.isSelected());
        variableNameHint.setText("留空时使用默认变量名：" + defaultName);
    }

    private void updateCustomTypeState() {
        if (customTypeField == null || customTypeRadio == null) {
            return;
        }
        customTypeField.setEnabled(customTypeRadio.isSelected());
        updateAvailabilityLabel();
    }

    private void updateAvailabilityLabel() {
        if (availabilityLabel == null || customTypeField == null) {
            return;
        }
        List<LoggerSupport.BuiltInType> available = LoggerSupport.getAvailableBuiltInTypes(project);
        String customType = customTypeField.getText().trim();
        boolean customAvailable = !customType.isEmpty()
                && LoggerSupport.isAvailable(project, customType);
        if (available.isEmpty() && !customAvailable) {
            availabilityLabel.setText("当前项目未找到任何可用的日志依赖，右键菜单将置灰。");
        } else {
            availabilityLabel.setText("");
        }
    }

    private @NotNull String selectedLoggerType() {
        for (Map.Entry<LoggerSupport.BuiltInType, JRadioButton> entry : loggerTypeButtons.entrySet()) {
            if (entry.getValue().isSelected()) {
                return entry.getKey().getTypeFqn();
            }
        }
        if (customTypeRadio != null && customTypeRadio.isSelected() && customTypeField != null) {
            return customTypeField.getText().trim();
        }
        return "";
    }

    @Nullable
    private static LoggerSupport.BuiltInType findBuiltIn(@NotNull String typeFqn) {
        for (LoggerSupport.BuiltInType type : LoggerSupport.BuiltInType.values()) {
            if (type.getTypeFqn().equals(typeFqn)) {
                return type;
            }
        }
        return null;
    }

    private static @NotNull String normalize(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private abstract static class DocumentAdapter implements DocumentListener {
        protected abstract void changed();

        @Override
        public void insertUpdate(DocumentEvent e) {
            changed();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            changed();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            changed();
        }
    }
}
