package com.silverescort.ops.mapper;

import com.silverescort.ops.dto.HospitalOrderCountRow;
import com.silverescort.ops.dto.PatrolOrderCandidate;
import com.silverescort.ops.dto.StatusCountRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OpsPatrolMapper {

    List<PatrolOrderCandidate> findLateArrivalOrders(@Param("cutoff") LocalDateTime cutoff);

    List<PatrolOrderCandidate> findMilestoneStagnantOrders(@Param("cutoff") LocalDateTime cutoff);

    List<PatrolOrderCandidate> findUnreturnedCustodyOrders(@Param("cutoff") LocalDateTime cutoff);

    List<StatusCountRow> countEscortsByAuditStatus();

    List<StatusCountRow> countOrdersByStatus();

    long countOpenAlerts();

    long countUnreturnedCustodyItems();

    List<HospitalOrderCountRow> countOrdersByHospital();

    List<Long> findOrderIdsReferencingFileUrl(@Param("fileUrl") String fileUrl);
}
