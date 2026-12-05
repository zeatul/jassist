package com.jassist.ui;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.Nullable;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/**
 * 欢迎窗口，{@link DialogWrapper} 默认即为模态对话框。
 */
public class WelcomeDialog extends DialogWrapper {

    public WelcomeDialog(@Nullable Project project) {
        super(project, true);
        setTitle("jassist");
        setModal(true);
        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(JBUI.Borders.empty(24, 32, 16, 32));

        JBLabel label = new JBLabel("欢迎使用 jassist");
        label.setFont(label.getFont().deriveFont(label.getFont().getSize2D() + 4f));
        panel.add(label, BorderLayout.CENTER);

        return panel;
    }

    @Override
    protected Action[] createActions() {
        return new Action[]{getOKAction()};
    }
}
