package com.migrator.app.common.utils.common;

public class AppUtil {
    public static String getMethodName() {
        return StackWalker.getInstance()
                .walk(frames -> frames.skip(1).findFirst())
                .map(StackWalker.StackFrame::getMethodName)
                .orElse("UnknownMethod");
    }
}
