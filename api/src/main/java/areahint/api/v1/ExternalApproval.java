package areahint.api.v1;

import java.util.UUID;
import java.util.function.Consumer;

/** 联动模组的待审业务。仅传递可向申请人及审批员展示的纯文本，业务内容与版本由来源模组持久化。 */
public final class ExternalApproval {
    private final String key, applicantName, dimension, title, details;
    private final UUID applicant;

    /** key 在来源模组内唯一，建议含业务版本。维度无关的申请可传空字符串。 */
    public ExternalApproval(String key, UUID applicant, String applicantName, String dimension, String title, String details) {
        if (key == null || !key.matches("[a-zA-Z0-9_.-]{1,128}") || applicant == null
                || !label(applicantName, 64) || !label(title, 128) || dimension == null
                || (!dimension.isEmpty() && !label(dimension, 128)) || details == null || details.length() > 4096)
            throw new ApiArgumentException(ErrorCode.INVALID_EXTERNAL_APPROVAL, "Invalid approval summary");
        this.key = key;
        this.applicant = applicant;
        this.applicantName = applicantName;
        this.dimension = dimension;
        this.title = title;
        this.details = details;
    }

    private static boolean label(String value, int max) {
        return value != null && !value.trim().isEmpty() && value.length() <= max
                && value.chars().noneMatch(Character::isISOControl);
    }

    public String key() { return key; }
    public UUID applicant() { return applicant; }
    public String applicantName() { return applicantName; }
    public String dimension() { return dimension; }
    public String title() { return title; }
    public String details() { return details; }

    /** 宿主已核验审批员。来源模组须复核业务权限与版本，在服务端主线程用 done 报告提交成功或失败。 */
    @FunctionalInterface
    public interface Handler {
        void review(UUID reviewer, ApprovalStatus result, String comment, Consumer<Boolean> done);
    }

    /** 仅在当前服务端会话有效。重启后按来源模组的待审记录重新注册。 */
    public interface Ticket extends Subscription {
        String requestId();
        /** 来源模组自己的审批入口已落盘时，登记实际结果。只接受批准、退回、拒绝。 */
        boolean resolve(UUID reviewer, String reviewerName, ApprovalStatus result, String comment);
        /** 撤下待审项，不会调用处理器。已结束或过期时无操作。 */
        @Override void close();
    }
}
