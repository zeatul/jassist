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
import com.jassist.constructor.ConstructorGenerator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 为当前类生成或刷新必需字段构造器。
 */
public class AddConstructorAction extends AnAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        PsiFile psiFile = e.getData(CommonDataKeys.PSI_FILE);
        PsiClass psiClass = findClassAtCaret(e);
        boolean visible = psiFile instanceof PsiJavaFile
                && ConstructorGenerator.isSupportedClass(psiClass);
        if (!visible) {
            e.getPresentation().setVisible(false);
            return;
        }
        e.getPresentation().setVisible(true);
        e.getPresentation().setEnabled(ConstructorGenerator.canGenerate(psiClass));
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        PsiClass psiClass = findClassAtCaret(e);
        if (project == null || psiClass == null) {
            return;
        }
        ConstructorGenerator.Result result = ConstructorGenerator.generate(project, psiClass);
        if (result.getWarning() != null) {
            Messages.showWarningDialog(project, result.getWarning(), "jassist");
            return;
        }
        if (result.isSignatureChanged() && result.getCallSiteCount() > 0) {
            String files = String.join(", ", result.getCallSiteFiles());
            Messages.showWarningDialog(project,
                    "构造器签名已更新，检测到 " + result.getCallSiteCount()
                            + " 处调用可能编译失败。\n请检查：" + files,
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
