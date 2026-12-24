package com.pitchlive.api.web;

import com.pitchlive.api.ApiProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 웹(Next.js)이 SSE를 직접 연결하므로 화면이 쓰는 경로에 GET만 CORS를 연다 (C11). */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ApiProperties props;

    public WebConfig(ApiProperties props) {
        this.props = props;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        for (String path : new String[] {"/matches/**", "/competitions/**", "/teams/**", "/players/**"}) {
            registry.addMapping(path)
                    .allowedOrigins(props.web().allowedOrigins().toArray(String[]::new))
                    .allowedMethods("GET");
        }
    }
}
