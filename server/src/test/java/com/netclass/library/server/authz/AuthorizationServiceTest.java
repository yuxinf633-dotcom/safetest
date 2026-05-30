package com.netclass.library.server.authz;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.server.resource.ResourceEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AuthorizationService 的权限矩阵测试。
 *
 * <p>这里重点验证三类服务端授权规则：角色等级足够时允许访问、外网禁止访问 3 级资源、
 * 请求动作和资源动作不匹配时拒绝访问。</p>
 */
class AuthorizationServiceTest {

    private final AuthorizationService authz = new AuthorizationService();

    @Test
    void allowsWhenLevelAndActionMatch() {
        // 用户等级 L2 访问 L1 查询资源，角色和密级都满足要求，应当放行。
        ResourceEntity book = new ResourceEntity(1001, "Book", 1, 1, "data", "path");
        AuthorizationResult r = authz.authorizeAccess(2, 1, false, book);
        assertTrue(r.allowed());
    }

    @Test
    void deniesExternalLevel3() {
        // 即使用户等级足够，外网访问 3 级涉密资源也必须被拦截。
        ResourceEntity secret = new ResourceEntity(3001, "Secret", 3, 2, "x", "secret.bin");
        AuthorizationResult r = authz.authorizeAccess(3, 2, true, secret);
        assertEquals(StatusCodes.ERR_OUTNET_LIMIT, r.status());
    }

    @Test
    void deniesWrongAction() {
        // 资源声明为查询类 action=1，客户端却按下载 action=2 访问，应返回动作非法。
        ResourceEntity book = new ResourceEntity(1001, "Book", 1, 1, "data", "path");
        AuthorizationResult r = authz.authorizeAccess(2, 2, false, book);
        assertEquals(StatusCodes.ERR_ACTION_INVALID, r.status());
    }
}
