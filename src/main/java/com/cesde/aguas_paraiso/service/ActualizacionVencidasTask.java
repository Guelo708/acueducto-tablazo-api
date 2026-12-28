package com.cesde.aguas_paraiso.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Mantiene al día el estado de las facturas sin depender del botón.
 *
 * Además de la ejecución diaria, se ejecuta al iniciar: si el servidor estaba
 * suspendido a medianoche, la tarea programada de ese día no llegó a correr.
 *
 * Se desactiva con app.facturas.actualizacion-automatica=false.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(
        name = "app.facturas.actualizacion-automatica",
        havingValue = "true",
        matchIfMissing = true
)
public class ActualizacionVencidasTask {

    private static final Logger log = LoggerFactory.getLogger(ActualizacionVencidasTask.class);

    private final FacturaService facturaService;

    public ActualizacionVencidasTask(FacturaService facturaService) {
        this.facturaService = facturaService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 5 0 * * *", zone = ReglaVencimiento.ZONA)
    public void actualizar() {
        try {
            int cantidad = facturaService.actualizarFacturasVencidas();
            log.info("Actualización automática de facturas: {} cambiaron de estado", cantidad);
        } catch (RuntimeException ex) {
            // Un fallo aquí no debe impedir que la aplicación inicie.
            log.error("No se pudo actualizar el estado de las facturas", ex);
        }
    }
}
