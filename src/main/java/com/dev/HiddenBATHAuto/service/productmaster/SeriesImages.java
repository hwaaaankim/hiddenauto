package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.AssetView;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional(readOnly=true)
public class SeriesImages {
  private final JdbcTemplate db;
  private final SeriesOrderService orders;
  public SeriesImages(JdbcTemplate db, SeriesOrderService orders){ this.db=db; this.orders=orders; }
  private static final String KEY="non_standard=? AND category_id=? AND series_id=?";
  private static final String FILE="/admin/api/product-master/studio/assets/series/";
  public List<String> list(boolean custom,long category,long series){
    return db.queryForList("SELECT image_id FROM tb_pm_series_image WHERE "+KEY+" ORDER BY seq",String.class,custom,category,series);
  }
  public Map<String,List<String>> covers(boolean custom){
    Map<String,List<String>> map=new HashMap<>();
    db.query("SELECT category_id,series_id,image_id FROM tb_pm_series_image WHERE non_standard=? AND seq=0",
      rs->{map.put(rs.getLong(1)+"|"+rs.getLong(2),List.of(rs.getString(3)));},custom);
    return map;
  }
  public static List<AssetView> views(long product,List<String> ids){
    return ids.stream().map(id->new AssetView("series-"+id,"시리즈 대표이미지",media(id).toString(),0,FILE+product+"/"+id,true)).toList();
  }
  private static final String MEMBER=" FROM tb_pm_series_image i JOIN v_pm_series_member m USING(non_standard,category_id,series_id) WHERE m.product_id=?";
  public List<AssetView> gallery(long product){
    return views(product, db.queryForList("SELECT i.image_id"+MEMBER+" ORDER BY i.seq",String.class,product));
  }
  public ResponseEntity<byte[]> file(long product,String id){
    var bytes=product==0 ? db.queryForList("SELECT jpeg FROM tb_pm_series_image WHERE image_id=?",byte[].class,id)
      : db.queryForList("SELECT i.jpeg"+MEMBER+" AND i.image_id=?",byte[].class,product,id);
    if(bytes.isEmpty())return ResponseEntity.notFound().build();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(media(id))
      .header("X-Content-Type-Options","nosniff").body(bytes.get(0));
  }
  // Existing UUIDs denote JPEG. PNG keys occupy the same CHAR(36) without reading BLOBs on listing.
  private static MediaType media(String id){
    return id.startsWith("png-") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
  }
  private static String newId(byte[] bytes){
    String uuid=UUID.randomUUID().toString();
    return bytes[0]==(byte)0x89 ? "png-"+uuid.replace("-","") : uuid;
  }
  private static byte[] normalized(MultipartFile file){
    if(file.isEmpty() || file.getSize()>4*1024*1024) throw invalid();
    try(var stream=file.getInputStream(); var input=ImageIO.createImageInputStream(stream);
        var out=new ByteArrayOutputStream()){
      var readers=ImageIO.getImageReaders(input);
      if(!readers.hasNext()) throw invalid();
      var reader=readers.next();
      try {
        boolean png="png".equalsIgnoreCase(reader.getFormatName());
        if(!png&&!"jpeg".equalsIgnoreCase(reader.getFormatName()))throw invalid();
        reader.setInput(input,true,true);
        if(reader.getWidth(0)!=1000 || reader.getHeight(0)!=1000)throw invalid();
        var image=reader.read(0);
        int ink=0, visible=0;
        outer: for(int y=0;y<1000;y++)for(int x=0;x<1000;x++){
          int px=image.getRGB(x,y);
          if((px>>>24)==0)continue;
          visible++;
          if((px&0xffffff)!=0xffffff && ++ink>=64)break outer;
        }
        if(visible<64||(visible==1000000&&ink<64))
          throw new IllegalArgumentException("이미지가 비어 있거나 흰색으로만 채워져 있습니다. 자르기와 배치를 확인해 주세요.");
        if(png){
          if(!ImageIO.write(image,"png",out))throw invalid();
          return out.toByteArray();
        }
        var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        try(var output=ImageIO.createImageOutputStream(out)){
          writer.setOutput(output);
          var p=writer.getDefaultWriteParam();
          p.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
          p.setCompressionQuality(0.96f);
          writer.write(null,new javax.imageio.IIOImage(image,null,null),p);
        } finally {writer.dispose();}
        return out.toByteArray();
      } finally { reader.dispose(); }
    } catch(IOException ex){throw invalid();}
  }
  private static IllegalArgumentException invalid(){
    return new IllegalArgumentException("이미지 순서 또는 파일이 올바르지 않습니다. 1000 × 1000 PNG 또는 JPG 변환 결과를 확인해 주세요.");
  }
  // Each new:N token names exactly one uploaded part. The first item is the cover.
  @Transactional(isolation=Isolation.READ_COMMITTED)
  public List<String> save(boolean custom,long category,long series,String before,String order,List<MultipartFile> files){
    List<String> tokens=order.isEmpty()?List.of():Arrays.asList(order.split(",",-1));
    if(new HashSet<>(tokens).size()!=tokens.size())throw invalid();
    var fresh=new HashMap<String,byte[]>();
    for(int n=0;n<files.size();n++){
      if(!tokens.contains("new:"+n))throw invalid();
      fresh.put("new:"+n,normalized(files.get(n)));
    }
    orders.ensureForGallery(custom,category,series);
    var old=list(custom,category,series);
    if(!String.join(",",old).equals(before))throw new IllegalArgumentException("이미 다른 곳에서 변경했습니다. 창을 다시 열어 확인해 주세요.");
    for(String t:tokens)if(!fresh.containsKey(t)&&!old.contains(t))throw invalid();
    for(String id:old)if(!tokens.contains(id))db.update("DELETE FROM tb_pm_series_image WHERE image_id=?",id);
    int seq=0;
    for(String t:tokens){
      if(fresh.containsKey(t))db.update("INSERT INTO tb_pm_series_image(image_id,non_standard,category_id,series_id,seq,jpeg) VALUES(?,?,?,?,?,?)",
        newId(fresh.get(t)),custom,category,series,seq,fresh.get(t));
      else db.update("UPDATE tb_pm_series_image SET seq=? WHERE image_id=?",seq,t);
      seq++;
    }
    return list(custom,category,series);
  }
}
