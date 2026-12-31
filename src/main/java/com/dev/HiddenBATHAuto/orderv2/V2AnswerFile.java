package com.dev.HiddenBATHAuto.orderv2;
import java.time.LocalDateTime;

@lombok.Getter
@lombok.Setter
public final class V2AnswerFile {
  private String id;
  private String ownerType;
  private Long ownerId;
  private String originalName;
  private String contentType;
  private long fileSize;
  private String diskName;
  private String createdBy;
  private LocalDateTime createdAt;
}
