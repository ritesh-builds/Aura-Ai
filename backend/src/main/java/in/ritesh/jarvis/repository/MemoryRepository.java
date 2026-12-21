package in.ritesh.jarvis.repository;

import in.ritesh.jarvis.entity.Memory;
import in.ritesh.jarvis.enums.MemoryStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemoryRepository extends JpaRepository<Memory, Long> {
    boolean existsByKey(String key);
    List<Memory> findByStatusOrderByUpdatedAtDescIdDesc(MemoryStatus status);
}
