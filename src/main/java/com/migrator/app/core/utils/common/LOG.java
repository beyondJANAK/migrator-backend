package com.migrator.app.core.utils.common;

import com.google.gson.Gson;
import com.migrator.app.core.context.RequestUrn;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The house log format. The trace id is read from {@link RequestUrn} rather than passed in, so
 * business methods do not carry a logging parameter through their signatures.
 */
@Slf4j
@Component
public class LOG {

    private static Gson gson;

    @Autowired
    private LOG(Gson gson) {
        LOG.gson = gson;
    }

    public static void info(String className, String methodName, String message, Object data) {
        if (data != null)
            log.info("[URN_{}] , {}:{}() MESSAGE : {} , DATA = {}", RequestUrn.get(), className, methodName, message, gson.toJson(data));
        else log.info("[URN_{}] , {}:{}() MESSAGE : {} ", RequestUrn.get(), className, methodName, message);
    }

    public static void error(String className, String methodName, String message, Object data) {
        if (data != null)
            log.error("[URN_{}] , {}:{}() MESSAGE : {} , DATA = {}", RequestUrn.get(), className, methodName, message, gson.toJson(data));
        else log.error("[URN_{}] , {}:{}() MESSAGE : {}", RequestUrn.get(), className, methodName, message);
    }
}
