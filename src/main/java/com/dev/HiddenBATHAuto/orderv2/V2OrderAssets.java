package com.dev.HiddenBATHAuto.orderv2;
import com.dev.HiddenBATHAuto.service.productmaster.ProductStudioService;
import com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import java.util.stream.Collectors;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;



import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(transactionManager="v2Tx",readOnly = true)
public class V2OrderAssets {
  private static final long MAX_SIZE = 20L * 1024 * 1024;
  private static final Set<String> ALLOWED =
      Set.of(
          "jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "csv", "xlsx", "xls", "docx", "doc",
          "pptx", "ppt", "zip", "hwp", "hwpx");
  private final V2Storage storage;
  private final ProductStudioService studio;
  @Value("${spring.upload.path}")
  private String uploadPath;

  private Path directory() {
    Path root=Paths.get(uploadPath).toAbsolutePath().normalize();
    if(root.getParent()==null)throw new IllegalStateException("V2 첨부파일 경로를 확인하세요.");
    Path dir=root.resolveSibling(root.getFileName()+"-v2-private");
    if(Files.isSymbolicLink(dir))throw new IllegalStateException("V2 저장 폴더는 심볼릭 링크일 수 없습니다.");
    return dir;
  }

  private Path path(V2AnswerFile a) {
    Path p = directory().resolve(a.getDiskName()).normalize();
    if (!p.startsWith(directory()) || !p.getParent().equals(directory()) || Files.isSymbolicLink(p)) throw new IllegalStateException("잘못된 파일 경로입니다.");
    return p;
  }

  public AssetView view(V2AnswerFile a) {
    return new AssetView(
        a.getId(),
        a.getOriginalName(),
        a.getContentType(),
        a.getFileSize(),
        "/customer/v2/shop/api/assets/" + a.getId(),
        a.getContentType().startsWith("image/"));
  }

  @Transactional("v2Tx")
  public List<AssetView> stage(List<MultipartFile> files, String actor) {
    if (files == null || files.isEmpty() || files.size() > 30)
      throw new IllegalArgumentException("파일은 한 번에 1~30개까지 등록할 수 있습니다.");
    List<AssetView> result = new ArrayList<>();
    for (MultipartFile file : files) {
      if (file == null || file.isEmpty() || file.getSize() > MAX_SIZE)
        throw new IllegalArgumentException("파일당 용량은 0바이트 초과 20MB 이하입니다.");
      String original =
          Optional.ofNullable(file.getOriginalFilename()).orElse("file").replace('\\', '/');
      original = original.substring(original.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "_");
      if (original.length() > 240 || original.isBlank())
        throw new IllegalArgumentException("파일명은 1~240자여야 합니다.");
      String ext = extension(original);
      if (!ALLOWED.contains(ext)) throw new IllegalArgumentException("지원하지 않는 파일 확장자입니다: " + ext);
      String type = detect(file, ext);
      V2AnswerFile asset = new V2AnswerFile();
      asset.setId(UUID.randomUUID().toString());
      asset.setOwnerType("STAGED");
      asset.setOriginalName(original);
      asset.setContentType(type);
      asset.setFileSize(file.getSize());
      asset.setDiskName(asset.getId() + "." + ext);
      asset.setCreatedBy(actor);
      asset.setCreatedAt(LocalDateTime.now());
      Path target = path(asset);
      try {
        Files.createDirectories(directory());
        try (InputStream in = file.getInputStream()) {
          Files.copy(in, target);
        }
        if (type.startsWith("image/") && !type.equals("image/webp")) checkImage(target);
        afterRollback(target);
        storage.jdbc.update("""
            insert into tb_v2_asset(id,original_name,content_type,file_size,disk_name,created_by,created_at)
            values(?,?,?,?,?,?,?)
            """,asset.getId(),asset.getOriginalName(),asset.getContentType(),asset.getFileSize(),
            asset.getDiskName(),actor,asset.getCreatedAt());
        result.add(view(asset));
      } catch (IOException | RuntimeException e) {
        deleteQuietly(target);
        if (e instanceof IllegalArgumentException ia) throw ia;
        throw new IllegalStateException("첨부파일 저장을 완료하지 못했습니다.", e);
      }
    }
    
    return result;
  }

  private static String extension(String name) {
    int dot = name.lastIndexOf('.');
    return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
  }

  private static String detect(MultipartFile file, String ext) {
    byte[] h;
    try (InputStream in = file.getInputStream()) {
      h = in.readNBytes(32);
    } catch (IOException e) {
      throw new IllegalArgumentException("파일을 읽을 수 없습니다.");
    }
    boolean jpeg =
        h.length >= 3 && (h[0] & 255) == 255 && (h[1] & 255) == 216 && (h[2] & 255) == 255;
    boolean png = h.length >= 8 && h[0] == (byte) 137 && h[1] == 80 && h[2] == 78 && h[3] == 71;
    boolean gif =
        h.length >= 6
            && new String(h, 0, 6, java.nio.charset.StandardCharsets.US_ASCII).matches("GIF8[79]a");
    boolean webp =
        h.length >= 12
            && h[0] == 82
            && h[1] == 73
            && h[2] == 70
            && h[3] == 70
            && h[8] == 87
            && h[9] == 69
            && h[10] == 66
            && h[11] == 80;
    boolean zip = h.length >= 4 && h[0] == 80 && h[1] == 75 && h[2] == 3 && h[3] == 4;
    boolean ole =
        h.length >= 8
            && h[0] == (byte) 0xd0
            && h[1] == (byte) 0xcf
            && h[2] == (byte) 0x11
            && h[3] == (byte) 0xe0;
    return switch (ext) {
      case "jpg", "jpeg" -> {
        signature(jpeg);
        yield "image/jpeg";
      }
      case "png" -> {
        signature(png);
        yield "image/png";
      }
      case "gif" -> {
        signature(gif);
        yield "image/gif";
      }
      case "webp" -> {
        signature(webp);
        yield "image/webp";
      }
      case "pdf" -> {
        signature(
            h.length >= 5 && h[0] == 37 && h[1] == 80 && h[2] == 68 && h[3] == 70 && h[4] == 45);
        yield "application/pdf";
      }
      case "zip", "xlsx", "docx", "pptx", "hwpx" -> {
        signature(zip);
        yield "application/octet-stream";
      }
      case "xls", "doc", "ppt", "hwp" -> {
        signature(ole);
        yield "application/octet-stream";
      }
      case "txt", "csv" -> {
        for (byte b : h) signature(b != 0);
        yield "text/plain";
      }
      default -> throw new IllegalArgumentException("지원하지 않는 파일입니다.");
    };
  }

  private static void signature(boolean valid) {
    if (!valid) throw new IllegalArgumentException("확장자와 파일 내용이 일치하지 않습니다.");
  }

  private static void checkImage(Path path) throws IOException {
    try (var input = ImageIO.createImageInputStream(path.toFile())) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw new IllegalArgumentException("이미지 정보를 읽을 수 없습니다.");
      var reader = readers.next();
      try {
        reader.setInput(input);
        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
        if (pixels <= 0 || pixels > 80_000_000)
          throw new IllegalArgumentException("이미지는 8천만 화소 이하로 등록해 주세요.");
      } finally {
        reader.dispose();
      }
    }
  }
  public void validateAnswers(Process process, Map<String, Answer> answers, String actor) {
    for (Question q : process.questions())
      if (q.control() == Control.FILE && !q.fixed())
        for (Field f : ProductStudioEngine.list(q.fields())) {
          Object raw =
              ProductStudioEngine.map(
                      ProductStudioEngine.map(answers)
                          .getOrDefault(q.key(), ProductStudioEngine.empty())
                          .fields())
                  .get(f.key());
          if (raw == null) continue;
          if (!(raw instanceof List<?> ids)) throw new IllegalArgumentException("파일 답변이 잘못되었습니다.");
          for (Object id : ids) {
            V2AnswerFile a = find(String.valueOf(id)).orElseThrow(() ->
                missingAttachment(q.labels(), f.labels()));
            if (!a.getOwnerType().equals("STAGED") || !a.getCreatedBy().equals(actor))
              throw new IllegalArgumentException("현재 사용자가 업로드한 파일을 선택해 주세요.");
            if (!ProductStudioEngine.list(f.extensions()).contains(extension(a.getOriginalName()))
                || a.getFileSize() > f.maxFileMB() * 1024L * 1024L)
              throw new IllegalArgumentException(
                  f.labels().customer() + " 파일 형식 또는 용량 제한을 확인해 주세요.");
          }
        }
  }

  private static NoSuchElementException missingAttachment(Labels question, Labels field) {
    List<String> names = Arrays.stream(new Labels[] {question, field})
        .filter(Objects::nonNull)
        .map(Labels::customer)
        .filter(Objects::nonNull)
        .map(String::strip)
        .filter(name -> !name.isEmpty())
        .distinct()
        .toList();
    String location = names.isEmpty() ? "" : String.join(" / ", names) + " ";
    return new NoSuchElementException(location + "첨부파일을 찾을 수 없습니다. "
        + "제품 페이지에서 파일을 다시 첨부하고 구성을 저장해 주세요.");
  }
  public ResponseEntity<Resource> content(V2AnswerFile a, boolean download) {
    Path p = path(a);
    if (!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)) throw new NoSuchElementException("첨부파일이 없습니다.");
    boolean inline = a.getContentType().startsWith("image/") && !download;
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(a.getOriginalName(), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(a.getContentType()))
        .contentLength(a.getFileSize())
        .body(new FileSystemResource(p));
  }
  private static void afterRollback(Path p) {
    if (TransactionSynchronizationManager.isSynchronizationActive())
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
              if (status != STATUS_COMMITTED) deleteQuietly(p);
            }
          });
  }
  private static void deleteQuietly(Path p) {
    try {
      Files.deleteIfExists(p);
    } catch (IOException e) {
      log.warn("제품 첨부파일 정리 실패: {}", p, e);
    }
  }
 
  public Optional<V2AnswerFile> find(String id) {
    return storage.jdbc.query("select * from tb_v2_asset where id=?", (r,i)->{
        var a=new V2AnswerFile();
        a.setId(r.getString("id")); a.setOwnerType("STAGED");
        a.setOriginalName(r.getString("original_name"));a.setContentType(r.getString("content_type"));
        a.setFileSize(r.getLong("file_size"));a.setCreatedBy(r.getString("created_by"));a.setDiskName(r.getString("disk_name"));
        return a;
    },id).stream().findFirst();
  }
  // Run the identical stored process, fixed answers and diagram engine. Only answer files are V2-specific.
  public Evaluation evaluateCustomerVerified(Long id, Map<String,Answer> answers, String actor) {
    Evaluation result=studio.evaluateTest(id,answers);
    validateAnswers(new Process(2,result.questions().stream().map(QuestionState::question).toList(),List.of()),result.answers(),actor);
    return result;
  }

  @Transactional(transactionManager="v2Tx",propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
  public void attach(long order, Map<String,Answer> answers,String actor) {
    Set<String> ids=new LinkedHashSet<>();
    for(var answer:map(answers).values()) if(answer!=null) for(var field:map(answer.fields()).values())
        if(field instanceof List<?> values) for(Object id:values)ids.add(String.valueOf(id));
    for(String id:ids) storage.jdbc.update("""
        insert into tb_v2_order_asset(order_id,asset_id)
        select ?,id from tb_v2_asset where id=? and created_by=?
        """,order,id,actor);
  }
  public List<Map<String,Object>> attached(long order){
    return storage.jdbc.queryForList("""
        select a.id,a.original_name from tb_v2_order_asset x join tb_v2_asset a on x.asset_id=a.id
        where x.order_id=? order by a.created_at,a.id
        """,order);
  }
  public ResponseEntity<Resource> download(long order,String id){
    if(storage.jdbc.queryForList("select asset_id from tb_v2_order_asset where order_id=? and asset_id=?",String.class,order,id).isEmpty())
        throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND);
    return content(find(id).orElseThrow(),true);
  }
  public Map<String,Answer> orderAnswers(ProductView p, Map<String,Answer> submitted, String actor) {
    if (p.nonStandard()) throw new IllegalArgumentException("규격제품만 처리할 수 있습니다.");
    Map<String,Answer> clean = new TreeMap<>();
    Set<String> allowed = new HashSet<>();
    List<Question> uploads = new ArrayList<>();
    for (GroupView g : list(p.orderQuestions())) {
      if (!g.active() || !g.askQuestion()) continue;
      allowed.add(g.key());
      Answer a = submitted.getOrDefault(g.key(),empty());
      if (a==null || !list(a.choices()).isEmpty() || a.diagram()!=null ||
          !g.fields().stream().map(Field::key).collect(Collectors.toSet()).containsAll(map(a.fields()).keySet()))
        throw new IllegalArgumentException(g.labels().customer()+" 입력 항목을 확인해 주세요.");
      Map<String,Object> fields = new TreeMap<>();
      for (Field f : g.fields()) {
        Object raw=map(a.fields()).get(f.key());
        String label=f.labels().customer();
        if (raw instanceof String str) raw=str.replace("\r\n","\n").replace('\r','\n').strip();
        if (raw==null || raw instanceof String str && str.isBlank() ||
            g.control()==Control.FILE && raw instanceof List<?> files && files.isEmpty()) {
          if (f.required() || g.control()==Control.FILE && f.minFiles()!=null && f.minFiles()>0)
            throw new IllegalArgumentException(label+" 항목을 입력해 주세요.");
          continue;
        }
        if (raw instanceof String text && text.codePoints().anyMatch(c -> Character.isISOControl(c) && c!=10 && c!=9))
          throw new IllegalArgumentException(label+" 입력 문자를 확인해 주세요.");
        String issue=valueError(g.control(),f,raw);
        if (issue!=null) throw new IllegalArgumentException(label+" · "+issue);
        if (raw instanceof List<?> ids && (new HashSet<>(ids).size()!=ids.size() ||
            ids.stream().anyMatch(x -> !(x instanceof String))))
          throw new IllegalArgumentException(label+" 첨부파일을 확인해 주세요.");
        fields.put(f.key(),g.control()==Control.NUMBER ? number(raw).stripTrailingZeros().toPlainString() : raw);
      }
      if (!fields.isEmpty()) clean.put(g.key(),new Answer(List.of(),fields,null));
      if (g.control()==Control.FILE)
        uploads.add(new Question(g.key(),g.id(),g.labels(),g.control(),false,true,false,false,
            g.question(),g.guide(),List.of(),g.fields(),List.of(),List.of(),null,g.helpDisplay()));
    }
    if (!allowed.containsAll(submitted.keySet()))
      throw new IllegalArgumentException("제품의 추가 질문이 변경되었습니다. 제품을 다시 확인해 주세요.");
    if (!uploads.isEmpty()) validateAnswers(new Process(2,uploads,List.of()),clean,actor);
    return clean;
  }
}
