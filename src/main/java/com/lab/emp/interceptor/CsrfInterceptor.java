package com.lab.emp.interceptor;

import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 跨站请求伪造（CSRF）防护：对会改变数据的请求校验 Origin 是否与服务端同源。
 *
 * <p>为什么需要：鉴权靠 Cookie，而浏览器对同源页面发起的请求会自动带上 Cookie。
 * 如果没有这道校验，第三方页面只要构造一个表单 POST 到 {@code /emps}，就能以已登录
 * 用户的身份改数据——接口本身没有任何办法区分「用户自己点的」和「别的站点代发的」。
 *
 * <p>为什么用 Origin 而不是 CSRF Token：
 * <ul>
 *   <li>本工程的 Client 是同源单页，没有跨域调用需求，同源校验就能覆盖全部攻击面；</li>
 *   <li>Token 方案要给每个写请求加头部，<b>所有接口回归脚本都得跟着改</b>，
 *       而它们正是验证「接口没被改坏」的手段，改动本身会削弱证据链；</li>
 *   <li>浏览器对跨源 POST 一定会带 {@code Origin}，这是规范行为，比 Referer 可靠
 *       （Referer 可被 Referrer-Policy 裁掉路径甚至整个头）。</li>
 * </ul>
 *
 * <p>为什么没有 Origin 时放行：curl、Postman、Apifox 等非浏览器客户端不发送该头，
 * 而 CSRF 的攻击前提是「浏览器自动带 Cookie」，非浏览器客户端本来就不在这个威胁模型里。
 * 若一律拒绝，整套回归脚本会全部失效，属于用错误的严格换取虚假的安全。
 *
 * <p>配套的第二道防线是 Cookie 的 {@code SameSite=Lax}（见 {@code META-INF/context.xml}）：
 * 即便校验被绕过，跨站 POST 也不会带上会话 Cookie。
 */
public class CsrfInterceptor implements HandlerInterceptor {

    /** 只读方法，无需校验。 */
    private static final Set<String> SAFE_METHODS =
            new HashSet<>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));

    private static final String FORBIDDEN_BODY =
            "{\"code\":403,\"message\":\"跨站请求被拒绝：Origin 与服务端不一致\",\"data\":null}";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (SAFE_METHODS.contains(request.getMethod().toUpperCase())) {
            return true;
        }
        String origin = request.getHeader("Origin");
        if (origin == null || origin.isEmpty()) {
            return true;
        }
        if (isSameOrigin(origin, request)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(FORBIDDEN_BODY);
        return false;
    }

    /**
     * 比较 Origin 与服务端地址。
     *
     * <p>只比 host 与端口，不比协议：本工程以 HTTP 部署在 8080，
     * 若日后放到 HTTPS 反向代理后面，协议会由代理终结，比较协议反而会造成误判。
     * 端口缺省时按协议补全（80 / 443），避免 {@code http://host} 与
     * {@code http://host:8080} 被误判为同源。
     */
    private boolean isSameOrigin(String origin, HttpServletRequest request) {
        try {
            URI uri = new URI(origin);
            if (uri.getHost() == null) {
                // "Origin: null" 出现在 file:// 页面与沙箱 iframe 中，按跨站处理
                return false;
            }
            String scheme = uri.getScheme() == null ? "http" : uri.getScheme();
            int port = uri.getPort();
            if (port < 0) {
                port = "https".equalsIgnoreCase(scheme) ? 443 : 80;
            }
            return uri.getHost().equalsIgnoreCase(request.getServerName())
                    && port == request.getServerPort();
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
