package com.pitchlive.consoleapi.catalog;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param eventDir 변환기 출력 폴더 (infra/hudl/event). 문자열로 받는다 — Path로 바로 바인딩하면
 *                 웹 애플리케이션에서 ServletContext 리소스로 해석돼 상대 경로("../..")가 깨진다.
 */
@ConfigurationProperties("hudl")
public record HudlProperties(String eventDir) {

    public Path eventDirPath() {
        return Path.of(eventDir);
    }
}
