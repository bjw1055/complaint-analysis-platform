package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintStats;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ComplaintServiceImpl implements ComplaintService {

    private final ComplaintRepository complaintRepository;

    public ComplaintServiceImpl(ComplaintRepository complaintRepository) {
        this.complaintRepository = complaintRepository;
    }

    @Override
    public ComplaintStats getStats(LocalDateTime since) {
        List<ComplaintStats.CategoryCount> categoryCounts = complaintRepository.countByCategory().stream()
                .map(row -> new ComplaintStats.CategoryCount((String) row[0], ((Number) row[1]).longValue()))
                .toList();
        return new ComplaintStats(
                complaintRepository.count(),
                complaintRepository.countByStatus(ComplaintStatus.CLASSIFIED),
                complaintRepository.countByCreatedAtGreaterThanEqual(since),
                categoryCounts);
    }
}
