package com.jassist.action;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.jassist.logger.LoggerSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 为当前类添加日志变量。
 */
public class AddLoggerAction extends AnAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        PsiFile psiFile = e.getData(CommonDataKeys.PSI_FILE);
        PsiClass psiClass = findClassAtCaret(e);
        boolean visible = psiFile instanceof PsiJavaFile && LoggerSupport.isSupportedClass(psiClass);
        if (!visible) {
            e.getPresentation().setVisible(false);
            return;
        }
        Project project = e.getProject();
        e.getPresentation().setVisible(true);
        e.getPresentation().setEnabled(project != null && LoggerSupport.hasAvailableLogger(project));
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        PsiClass psiClass = findClassAtCaret(e);
        if (project == null || psiClass == null) {
            return;
        }
        if (!LoggerSupport.addLogger(project, psiClass)) {
            Messages.showInfoMessage(project,
                    "未添加日志变量：字段已存在，或当前项目没有可用的日志类型。",
                    "jassist");
        }
    }

    @Nullable
    private static PsiClass findClassAtCaret(@NotNull AnActionEvent e) {
        Editor editor = e.getData(CommonDataKeys.EDITOR);
        PsiFile psiFile = e.getData(CommonDataKeys.PSI_FILE);
        if (editor == null || psiFile == null) {
            return null;
        }
        int offset = editor.getCaretModel().getOffset();
        PsiElement element = psiFile.findElementAt(offset);
        if (element == null && offset > 0) {
            element = psiFile.findElementAt(offset - 1);
        }
        if (element == null) {
            return null;
        }
        return PsiTreeUtil.getParentOfType(element, PsiClass.class);
    }
}
