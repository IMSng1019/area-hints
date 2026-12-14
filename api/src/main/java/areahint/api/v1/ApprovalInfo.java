package areahint.api.v1;

import java.util.UUID;

// 只暴露申请摘要，不传递审批文档或未公开的扩展数据。
public final class ApprovalInfo {
    private final String requestId, operation;
    private final UUID applicant;
    private final ApprovalStatus status;

    public ApprovalInfo(String requestId, UUID applicant, ApprovalStatus status, String operation) {
        this.requestId = requestId;
        this.applicant = applicant;
        this.status = status;
        this.operation = operation;
    }
    public String requestId() { return requestId; }
    public UUID applicant() { return applicant; }
    public ApprovalStatus status() { return status; }
    public String operation() { return operation; }
}
