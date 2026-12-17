package com.example.tasktracker.export;

import com.example.tasktracker.service.ExportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ExportWorker {

    private static final Logger log =
            LoggerFactory.getLogger(ExportWorker.class);

    private final ExportService exportService;

    public ExportWorker(ExportService exportService) {
        this.exportService = exportService;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRequested(ExportRequested event) {

        try {
            exportService.markRunning(event.exportId());
            exportService.run(event.exportId());

        } catch (RuntimeException e) {
            log.error("Выгрузка id={} упала", event.exportId(), e);

            exportService.fail(event.exportId());
        }
    }
}