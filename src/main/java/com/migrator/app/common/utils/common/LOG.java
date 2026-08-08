package com.migrator.app.common.utils.common;

import com.google.gson.Gson;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class LOG {

    private static Gson gson;

    @Autowired
    private LOG(Gson gson) {
        LOG.gson = gson;
    }

    public static void info(String urn, String className, String methodName, String message, Object data) {
        if (data != null)
            log.info("[URN_{}] , {}:{}() MESSAGE : {} , DATA = {}", urn, className, methodName, message, gson.toJson(data));
        else log.info("[URN_{}] , {}:{}() MESSAGE : {} ", urn, className, methodName, message);
    }

    public static void error(String urn, String className, String methodName, String message, Object data) {
        if (data != null)
            log.error("[URN_{}] , {}:{}() MESSAGE : {} , DATA = {}", urn, className, methodName, message, gson.toJson(data));
        else log.error("[URN_{}] , {}:{}() MESSAGE : {}", urn, className, methodName, message);
    }
}
