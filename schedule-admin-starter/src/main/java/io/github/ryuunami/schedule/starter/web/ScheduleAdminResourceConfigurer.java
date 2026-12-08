package io.github.ryuunami.schedule.starter.web;

import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * 静态资源映射：将 /{uiPath}/** 映射至内嵌在 JAR 内的前端产物目录。
 */
public class ScheduleAdminResourceConfigurer implements WebMvcConfigurer {

    private static final String BASE_LOCATION = "classpath:/META-INF/resources/schedule-admin/";

    private final String normalizedUiPath;

    public ScheduleAdminResourceConfigurer(String uiPath) {
        this.normalizedUiPath = ScheduleAdminUiController.normalizePath(uiPath);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        CacheControl immutableCache = CacheControl.maxAge(Duration.ofDays(30)).cachePublic();

        registry.addResourceHandler(normalizedUiPath + "/assets/**")
                .addResourceLocations(BASE_LOCATION + "assets/")
                .setCacheControl(immutableCache);
        registry.addResourceHandler(normalizedUiPath + "/js/**")
                .addResourceLocations(BASE_LOCATION + "js/")
                .setCacheControl(immutableCache);
        registry.addResourceHandler(normalizedUiPath + "/css/**")
                .addResourceLocations(BASE_LOCATION + "css/")
                .setCacheControl(immutableCache);
        registry.addResourceHandler(normalizedUiPath + "/jse/**")
                .addResourceLocations(BASE_LOCATION + "jse/")
                .setCacheControl(immutableCache);

        registry.addResourceHandler(normalizedUiPath + "/**")
                .addResourceLocations(BASE_LOCATION)
                .setCacheControl(CacheControl.noCache());
    }
}
