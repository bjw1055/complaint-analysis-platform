package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintStatistics;
import com.complaintplatform.complaint.ComplaintStatistics.CategoryCount;
import com.complaintplatform.complaint.ComplaintStatisticsService;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ComplaintStatisticsServiceImpl implements ComplaintStatisticsService {

    private final ComplaintRepository complaintRepository;

    public ComplaintStatisticsServiceImpl(ComplaintRepository complaintRepository) {
        this.complaintRepository = complaintRepository;
    }

    @Override
    public ComplaintStatistics statistics(LocalDateTime since) {
        Map<ComplaintStatus, Long> byStatus = new EnumMap<>(ComplaintStatus.class);
        for (Object[] row : complaintRepository.countByStatus()) {
            byStatus.put((ComplaintStatus) row[0], ((Number) row[1]).longValue());
        }
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();

        List<CategoryCount> categories = complaintRepository.countByCategory().stream()
                .map(row -> new CategoryCount((String) row[0], ((Number) row[1]).longValue()))
                .toList();

        return new ComplaintStatistics(
                total,
                byStatus.getOrDefault(ComplaintStatus.CLASSIFIED, 0L),
                byStatus.getOrDefault(ComplaintStatus.FAILED, 0L),
                byStatus.getOrDefault(ComplaintStatus.RECEIVED, 0L),
                complaintRepository.countByCreatedAtGreaterThanEqual(since),
                categories);
    }
}
