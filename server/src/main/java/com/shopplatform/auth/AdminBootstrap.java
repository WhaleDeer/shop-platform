package com.shopplatform.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AccountMapper accountMapper;
    private final PasswordEncoder passwordEncoder;
    private final String adminUsername;
    private final String adminPassword;

    public AdminBootstrap(AccountMapper accountMapper, PasswordEncoder passwordEncoder,
                          @Value("${app.admin.username:admin}") String adminUsername,
                          @Value("${app.admin.password:}") String adminPassword) {
        this.accountMapper = accountMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long exists = accountMapper.selectCount(new LambdaQueryWrapper<Account>()
                .eq(Account::getLoginName, adminUsername));
        if (exists != null && exists > 0) {
            return;
        }
        if (adminPassword == null || adminPassword.isBlank()) {
            throw new IllegalStateException("未配置平台管理员初始密码 app.admin.password（生产环境通过 SHOP_ADMIN_PASSWORD 注入）");
        }
        Account admin = new Account();
        admin.setLoginName(adminUsername);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setNickname("平台管理员");
        admin.setAdminLevel("SUPER");
        admin.setStatus("ACTIVE");
        accountMapper.insert(admin);
        log.info("已创建超级管理员账号 {}", adminUsername);
    }
}
