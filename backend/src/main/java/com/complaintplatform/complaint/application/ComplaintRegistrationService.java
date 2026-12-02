package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.domain.Complaint;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import com.complaintplatform.complaint.domain.PersonalInfoMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * 민원 등록. complaint 모듈 안(ComplaintController)에서만 쓴다.
 *
 * <p>이 클래스에는 일부러 트랜잭션을 걸지 않는다 (@Transactional을 붙이지 않는다).
 * <ul>
 *   <li>분류 호출(최대 3초) 동안 DB 연결을 잡고 있지 않기 위해서다.</li>
 *   <li>분류가 실패해도 접수된 민원이 되돌려지지 않게 하기 위해서다. 두 번의 save()는 각각 따로 커밋된다.</li>
 *   <li>user 모듈 서비스처럼 @Transactional(readOnly = true)를 붙이면 읽기 전용 연결이라 저장 자체가 실패한다.</li>
 * </ul>
 */
@Service
public class ComplaintRegistrationService {

    private static final Logger log = LoggerFactory.getLogger(ComplaintRegistrationService.class);

    private final ComplaintRepository complaintRepository;
    private final ComplaintClassifier complaintClassifier;

    public ComplaintRegistrationService(ComplaintRepository complaintRepository,
                                        ComplaintClassifier complaintClassifier) {
        this.complaintRepository = complaintRepository;
        this.complaintClassifier = complaintClassifier;
    }

    /**
     * 개인정보를 가린 뒤 접수(RECEIVED)로 저장하고, model-service로 분류해서 결과(CLASSIFIED 또는 FAILED)를 저장한다.
     * 분류가 실패해도 예외 없이 FAILED 상태로 돌려준다.
     */
    public ComplaintDetail register(Long userId, String title, String content) {
        Complaint complaint = complaintRepository.save(Complaint.receive(
                userId, PersonalInfoMasker.mask(title.strip()), PersonalInfoMasker.mask(content.strip())));
        ComplaintDetail received = ComplaintDetail.from(complaint);

        complaintClassifier.classify(complaint.getTitle(), complaint.getContent())
                .ifPresentOrElse(
                        result -> complaint.markClassified(result.category(), result.confidence(), result.modelVersion()),
                        complaint::markFailed);
        if (complaint.getStatus() == ComplaintStatus.FAILED) {
            log.warn("민원 {} 분류 실패, FAILED로 저장한다.", complaint.getId());
        }

        try {
            return ComplaintDetail.from(complaintRepository.save(complaint));
        } catch (DataAccessException e) {
            // 접수는 이미 저장됐으므로 등록은 성공으로 보고, DB에 남은 상태(RECEIVED)를 그대로 돌려준다.
            log.warn("민원 {}의 분류 결과를 저장하지 못해 RECEIVED로 남는다 ({}).",
                    complaint.getId(), e.getClass().getSimpleName());
            return received;
        }
    }
}
