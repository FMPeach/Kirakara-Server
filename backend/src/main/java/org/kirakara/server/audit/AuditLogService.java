package org.kirakara.server.audit;

import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository repository;

    public AuditLogService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void record(
            AuthenticatedUser actor,
            String action,
            String entityType,
            long entityId,
            String summary) {
        repository.insert(actor.id(), action, entityType, entityId, summary);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogView> findPage(
            String query,
            String action,
            String entityType,
            int page,
            int pageSize) {
        return repository.findPage(query, action, entityType, page, pageSize);
    }
}
