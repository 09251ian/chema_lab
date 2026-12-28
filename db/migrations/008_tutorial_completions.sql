-- Module: first-time borrower tutorial completion tracking
CREATE TABLE IF NOT EXISTS tutorial_completions (
    completion_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    feature_key VARCHAR(60) NOT NULL,
    completed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tutorial_user FOREIGN KEY (user_id)
        REFERENCES users(user_id) ON DELETE CASCADE,
    UNIQUE KEY uq_tutorial_user_feature (user_id, feature_key)
) ENGINE=InnoDB;
