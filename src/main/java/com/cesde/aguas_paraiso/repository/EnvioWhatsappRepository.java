package com.cesde.aguas_paraiso.repository;

import com.cesde.aguas_paraiso.model.entity.EnvioWhatsapp;
import com.cesde.aguas_paraiso.model.enums.EstadoEnvioWhatsapp;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EnvioWhatsappRepository extends JpaRepository<EnvioWhatsapp, Long> {

    boolean existsByCedulaAndEstadoNotAndFechaCreacionAfter(
            String cedula, EstadoEnvioWhatsapp estado, LocalDateTime desde);

    @Query("""
        SELECT e FROM EnvioWhatsapp e
        WHERE e.id IN (SELECT MAX(x.id) FROM EnvioWhatsapp x GROUP BY x.cedula)
    """)
    List<EnvioWhatsapp> buscarUltimoPorCedula();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM EnvioWhatsapp e WHERE e.id = :id")
    Optional<EnvioWhatsapp> buscarPorIdParaActualizar(@Param("id") Long id);
}
