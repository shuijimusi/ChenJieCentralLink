package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.service.ApiKeyService;
import com.anyvcentrallink.server.service.AppAuthService;
import com.anyvcentrallink.server.service.AppRuntimeService;
import com.anyvcentrallink.server.service.UserProvisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * 应用对外发布地址。
 * 访问形如：/publish/{route}/{appId}?UserName=&Name=&Department=&Role=&ApiKey=
 * 四个身份参数必须全部出现（值可以为空），缺少任意一个直接拒绝；仅已发布应用可访问。
 * ApiKey（发布时生成，下线后修改代码、再发布会刷新）可放请求头，也可放 URL 查询参数，
 * 两者都带时以请求头为准，便于浏览器/内网穿透直接打开。
 * 请求成功后自动落地用户：不存在新增，存在按本次信息更新。
 */
@Controller
@RequiredArgsConstructor
public class AppRuntimeController {

    private final AppRuntimeService runtimeService;
    private final ApiKeyService apiKeyService;
    private final UserProvisionService userProvisionService;
    private final AppAuthService authService;

    @GetMapping("/publish/{route}/{appId}")
    public ResponseEntity<String> render(@PathVariable String route,
                                         @PathVariable String appId,
                                         @RequestHeader(name = "ApiKey", required = false) String apiKeyHeader,
                                         @RequestParam(name = "ApiKey", required = false) String apiKeyParam,
                                         @RequestParam(name = "UserName", required = false) String userName,
                                         @RequestParam(name = "Name", required = false) String name,
                                         @RequestParam(name = "Department", required = false) String department,
                                         @RequestParam(name = "Role", required = false) String role) {
        String[] identity = resolveIdentity(userName, name, department, role);
        AppEntity app = runtimeService.requirePublished(route, appId);
        String apiKey = StringUtils.hasText(apiKeyHeader) ? apiKeyHeader : apiKeyParam;
        if (!apiKeyService.matches(app.getApiKey(), apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ApiKey 不正确或已失效，请使用最近一次发布返回的 ApiKey");
        }
        return renderApp(app, identity[0], identity[1], identity[2], identity[3]);
    }

    /**
     * spec147 对外地址规范：/app-publish/{appKey}?UserName=&Name=&Department=&Role=
     * appKey 即应用ID（兼容旧发布路由）；四个身份参数必须全部出现，值可以为空。
     * 该地址不再强制 ApiKey，便于浏览器/内网穿透直接打开；显式携带 ApiKey 时仍会校验。
     */
    @GetMapping("/app-publish/{appKey}")
    public ResponseEntity<String> renderByAppKey(@PathVariable String appKey,
                                                 @RequestHeader(name = "ApiKey", required = false) String apiKeyHeader,
                                                 @RequestParam(name = "ApiKey", required = false) String apiKeyParam,
                                                 @RequestParam(name = "UserName", required = false) String userName,
                                                 @RequestParam(name = "Name", required = false) String name,
                                                 @RequestParam(name = "Department", required = false) String department,
                                                 @RequestParam(name = "Role", required = false) String role) {
        String[] identity = resolveIdentity(userName, name, department, role);
        AppEntity app = runtimeService.requirePublishedByKey(appKey);
        String apiKey = StringUtils.hasText(apiKeyHeader) ? apiKeyHeader : apiKeyParam;
        if (StringUtils.hasText(apiKey) && !apiKeyService.matches(app.getApiKey(), apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ApiKey 不正确或已失效，请使用最近一次发布返回的 ApiKey");
        }
        return renderApp(app, identity[0], identity[1], identity[2], identity[3]);
    }

    /**
     * 平台内直接打开发布链接时允许省略身份参数：缺哪个就用当前登录用户补哪个，
     * 便于发布弹窗里的「外部链接」在浏览器里一键打开；外部系统仍按规范显式传参。
     */
    private String[] resolveIdentity(String userName, String name, String department, String role) {
        if (userName == null || name == null || department == null || role == null) {
            UserEntity user = authService.currentUser();
            if (user != null) {
                if (userName == null) {
                    userName = user.getUsername();
                }
                if (name == null) {
                    name = StringUtils.hasText(user.getRealname()) ? user.getRealname() : user.getUsername();
                }
                if (department == null) {
                    department = user.getDepartment() == null ? "" : user.getDepartment();
                }
                if (role == null) {
                    role = user.getRoles() == null ? "" : String.join(",", user.getRoles());
                }
            }
        }
        runtimeService.validateParams(userName, name, department, role);
        return new String[]{userName, name == null ? "" : name,
                department == null ? "" : department, role == null ? "" : role};
    }

    private ResponseEntity<String> renderApp(AppEntity app, String userName, String name,
                                             String department, String role) {
        userProvisionService.touch(userName, name, department, role);
        String html = runtimeService.renderHtml(app, userName, name, department, role);
        return ResponseEntity.status(HttpStatus.OK)
                .contentType(MediaType.TEXT_HTML)
                .header("X-App-Id", app.getId())
                .body(html);
    }
}
