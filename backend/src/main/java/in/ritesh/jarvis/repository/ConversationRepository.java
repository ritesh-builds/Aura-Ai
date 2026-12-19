package in.ritesh.jarvis.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import in.ritesh.jarvis.entity.Conversation;

public interface ConversationRepository extends JpaRepository<Conversation, String> {
    List<Conversation> findAllByOrderByUpdatedAtDesc();
}
