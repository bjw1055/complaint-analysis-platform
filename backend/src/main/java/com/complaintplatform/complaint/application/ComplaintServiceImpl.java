package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintBrief;
import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintStats;
import com.complaintplatform.complaint.ComplaintText;
import com.complaintplatform.complaint.domain.Complaint;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    @Override
    public List<ComplaintText> getRecentTexts(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit은 1 이상이어야 합니다: " + limit);
        }
        List<ComplaintText> texts = new ArrayList<>(complaintRepository.findAllByOrderByIdDesc(Limit.of(limit)).stream()
                .map(complaint -> new ComplaintText(complaint.getId(), complaint.getTitle(), complaint.getContent()))
                .toList());
        Collections.reverse(texts); // 최근 것부터 골랐으니 등록 순서로 되돌린다
        return texts;
    }

    @Override
    public List<ComplaintBrief> getBriefs(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Complaint> byId = complaintRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Complaint::getId, Function.identity()));
        return ids.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(complaint -> new ComplaintBrief(complaint.getId(), complaint.getTitle(), complaint.getCategory(),
                        complaint.getStatus().name(), complaint.getCreatedAt()))
                .toList();
    }
}
