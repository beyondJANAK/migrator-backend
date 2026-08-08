package com.migrator.app.common.config;

import com.github.pagehelper.PageInterceptor;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.plugin.Interceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.util.Properties;

/**
 * Postgres pagination for MyBatis raw-SQL list queries. The reference project uses
 * mybatis-plus's PaginationInnerInterceptor(DbType.POSTGRE_SQL); this project uses plain
 * mybatis-spring-boot-starter (per the task spec), so PageHelper's PageInterceptor is the
 * current equivalent - same job (rewrite the SQL with LIMIT/OFFSET), different library.
 *
 * <p>MapperScan is restricted to interfaces annotated {@code @Mapper} (annotationClass) -
 * without this, scanning the whole feature package tree also picks up plain Spring Data/JPA
 * repositories (e.g. UserRepository) as MyBatis mapper candidates, which collides with their
 * real JpaRepository bean definition at startup.</p>
 */
@Configuration
@EnableTransactionManagement
@MapperScan(basePackages = "com.migrator.app.feature", annotationClass = Mapper.class)
public class MyBatisConfig {

    @Bean
    public Interceptor pageInterceptor() {
        PageInterceptor interceptor = new PageInterceptor();
        Properties properties = new Properties();
        properties.setProperty("helperDialect", "postgresql");
        properties.setProperty("reasonable", "true");
        interceptor.setProperties(properties);
        return interceptor;
    }
}
