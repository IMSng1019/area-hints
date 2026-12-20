package example;

import areahint.api.v1.ApprovalStatus;
import areahint.api.v1.AreasHintApi;
import areahint.api.v1.ExternalApproval;
import java.util.UUID;

/** 示例只依赖 Java 8 和 SDK。来源模组保存申请，启动后逐项调用 register 恢复仍待审的版本。 */
public final class PublicationReview {
    private PublicationReview() {}

    /** 返回 true 表示该版本的审核结果已持久化，包括拒绝和退回。 */
    public interface Publications {
        boolean review(UUID document, int version, UUID operator, ApprovalStatus status, String comment);
    }

    public static ExternalApproval.Ticket register(Object container, UUID applicant, String name, UUID document,
                                                    int version, Publications publications) {
        ExternalApproval form = new ExternalApproval("publication." + document + "." + version,
                applicant, name, "", "公告发布 v" + version, "申请向全服发布公告 " + document);
        return AreasHintApi.server().registerApproval(container, form, (operator, status, comment, done) -> {
            // 由业务层校验操作者权限、文档版本与待审状态，保存失败时保留待审项。
            boolean saved = publications.review(document, version, operator, status, comment);
            done.accept(saved);
        });
    }
}
