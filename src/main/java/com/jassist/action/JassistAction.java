package com.jassist.action;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.jassist.ui.WelcomeDialog;
import org.jetbrains.annotations.NotNull;

/**
 * 编辑器右键菜单中的 jassist 入口。
 */
public class JassistAction extends AnAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        // 读取 VirtualFile 属于 VFS 访问，放到 BGT 更安全
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        // 只在 Java 文件的编辑器中显示
        VirtualFile file = e.getData(CommonDataKeys.VIRTUAL_FILE);
        boolean isJavaFile = file != null && !file.isDirectory()
                && "java".equalsIgnoreCase(file.getExtension());
        e.getPresentation().setEnabledAndVisible(isJavaFile);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) {
            return;
        }
        new WelcomeDialog(project).show();
    }
}
