package com.pif.api.learning;

/** Classifies FinStories comment text for toxicity / profanity before persistence. */
public interface CommentModerator {

  enum Decision {
    ALLOW,
    FLAG,
    BLOCK
  }

  Decision moderate(String body);
}
