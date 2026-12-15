package com.manzilflow.notification.event;

/** A branded HTML email (with a plain-text twin) to send after the transaction commits. */
public record HtmlEmailRequestedEvent(String eventType, String to, String subject,
                                      String html, String text) {}
