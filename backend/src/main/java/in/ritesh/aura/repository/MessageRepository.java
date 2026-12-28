package in.ritesh.aura.repository;

import in.ritesh.aura.entity.Message;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageRepository extends JpaRepository<Message, Long> {
    List<Message> findByConversationIdOrderById(String id);
    List<Message> findTop2ByConversationIdOrderByIdDesc(String id);
}
