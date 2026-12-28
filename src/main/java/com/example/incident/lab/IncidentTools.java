package com.example.incident.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** Tools the model can call. Uses sample data in place of a real monitoring system. */
class IncidentTools {

  private static final Map<String, String> DEPLOYMENTS = Map.of(
      "payment-service", "version 2.4.1, deployed today at 10:05. Change: database pool size reduced from 50 to 10",
      "order-service", "version 1.9.0, deployed 6 days ago. Change: new receipt template");
  private static final Map<String, String> STATUS = Map.of(
      "payment-service", "DEGRADED, error rate 18%, database pool 10 of 10 in use",
      "order-service", "HEALTHY, error rate 0.1%");

  /** Records each call, so the response shows which tools the model chose. */
  final List<String> calls = new ArrayList<>();

  @Tool(description = "Get the latest deployment of a service: version, time and what changed")
  String getLatestDeployment(@ToolParam(description = "Service name, for example payment-service") String service) {
    calls.add("getLatestDeployment(" + service + ")");
    return DEPLOYMENTS.getOrDefault(service, "Unknown service: " + service);
  }

  @Tool(description = "Get the current health status and error rate of a service")
  String getServiceStatus(@ToolParam(description = "Service name, for example payment-service") String service) {
    calls.add("getServiceStatus(" + service + ")");
    return STATUS.getOrDefault(service, "Unknown service: " + service);
  }
}
