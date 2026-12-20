package com.reviewbot.repository;

import com.reviewbot.entities.PullRequestFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PullRequestFileRepository
        extends JpaRepository<PullRequestFile, Long> {

    List<PullRequestFile> findByReviewJobId(Long reviewJobId);
}