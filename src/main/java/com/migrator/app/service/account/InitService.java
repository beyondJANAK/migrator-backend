package com.migrator.app.service.account;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.res.init.InitRes;
import com.migrator.app.mapper.account.InitMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class InitService {
    private final InitMapper initMapper;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    public InitRes getInit() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return initMapper.getInit(authenticatedUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
    }
}
