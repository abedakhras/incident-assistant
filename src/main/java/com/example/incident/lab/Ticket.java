package com.example.incident.lab;

import java.util.List;

/** Sample error with its expected category, used to score prompt strategies. */
record Ticket(String text, Category expected) {

  enum Category { DATABASE, NETWORK, CODE_BUG, CONFIGURATION }

  static final List<Ticket> TEST_SET = List.of(
      new Ticket("HikariPool-1 - Connection is not available, request timed out after 30000ms", Category.DATABASE),
      new Ticket("Deadlock found when trying to get lock; try restarting transaction", Category.DATABASE),
      new Ticket("java.net.UnknownHostException: payments.internal", Category.NETWORK),
      new Ticket("Connection reset by peer while calling shipping-service", Category.NETWORK),
      new Ticket("ArrayIndexOutOfBoundsException: Index 5 out of bounds for length 5 at CartService.java:40", Category.CODE_BUG),
      new Ticket("ClassCastException: class Integer cannot be cast to class String at PriceMapper.java:22", Category.CODE_BUG),
      new Ticket("Could not resolve placeholder 'mail.host' in value \"${mail.host}\"", Category.CONFIGURATION),
      new Ticket("Application failed to start: required environment variable JWT_SECRET is not set", Category.CONFIGURATION));
}
