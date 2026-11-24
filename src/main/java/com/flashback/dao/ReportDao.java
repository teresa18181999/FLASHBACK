package com.flashback.dao;

import com.flashback.model.Report;
import com.flashback.model.ReportStatus;

import java.util.List;

public interface ReportDao extends CrudDao<Long, Report> {
    List<Report> findByStatus(ReportStatus status);
}