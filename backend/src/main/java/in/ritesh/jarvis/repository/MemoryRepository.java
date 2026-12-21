package in.ritesh.jarvis.repository;

import in.ritesh.jarvis.entity.Memory;
import in.ritesh.jarvis.enums.MemoryStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface MemoryRepository extends JpaRepository<Memory, Long>, JpaSpecificationExecutor<Memory> {
    boolean existsByKey(String key);
    List<Memory> findByStatusOrderByUpdatedAtDescIdDesc(MemoryStatus status);
}
