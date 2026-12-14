package areahint.api.v1;

import java.util.UUID;

/** 只暴露申请摘要，不传递审批文档或未公开的扩展数据。 */
public final class ApprovalInfo implements ApiResult<ApprovalStatus> {
    private final String requestId, operation;
    private final UUID applicant;
    private final ApprovalStatus status;

    /** 用申请编号、申请人、状态和操作名构造摘要。 */
    public ApprovalInfo(String requestId, UUID applicant, ApprovalStatus status, String operation) {
        this.requestId = requestId;
        this.applicant = applicant;
        this.status = status;
        this.operation = operation;
    }
    /** 服务端分配的申请编号。 */
    public String requestId() { return requestId; }
    /** 提交申请的玩家 UUID。 */
    public UUID applicant() { return applicant; }
    /** 当前审批状态。 */
    public ApprovalStatus status() { return status; }
    /** 申请本身的审批结果，独立于读取该记录是否成功。 */
    public ErrorCode error() { return status.error(); }
    /** 审批系统记录的操作名。 */
    public String operation() { return operation; }
}
