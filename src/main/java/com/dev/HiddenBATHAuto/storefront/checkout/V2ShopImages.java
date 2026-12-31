package com.dev.HiddenBATHAuto.storefront.checkout;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.AssetView;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.GroupView;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.ProductView;
import com.dev.HiddenBATHAuto.orderv2.V2DevDatabase;
import com.dev.HiddenBATHAuto.orderv2.V2Storage;
import com.dev.HiddenBATHAuto.service.productmaster.ProductStorefrontService;
import com.dev.HiddenBATHAuto.service.productmaster.ProductStudioExtensionService.TopicView;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Conditional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Only inspect image IDs in an already authorized storefront response.
 * Never expose disk names or modify product definitions, options, hashes or uploads.
 */
@Service
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@Conditional(V2DevDatabase.class)
public class V2ShopImages {
    private static final Logger log = LoggerFactory.getLogger(V2ShopImages.class);
    private final NamedParameterJdbcTemplate db;
    private final Path base;

    public V2ShopImages(V2Storage storage, @Value("${spring.upload.path}") String uploadPath) {
        this.db = new NamedParameterJdbcTemplate(storage.jdbc);
        this.base = Path.of(uploadPath).toAbsolutePath().normalize().resolve("product-master/studio-assets");
    }

    // Preserve the existing ApiResponse properties. The extra field applies only to V2 page rendering.
    public record Result(boolean success, String message, Object data, Set<String> unavailableImages) {}

    public Result catalog(List<ProductStorefrontService.Collection> catalog) {
        var refs = new References();
        catalog.forEach(section -> section.series().forEach(s -> refs.images(s.assets())));
        return refs.response(catalog);
    }

    public Result series(ProductStorefrontService.SeriesDetail detail) {
        var refs = new References();
        refs.images(detail.series().assets());
        refs.product(detail.representative());
        detail.products().forEach(card -> refs.images(card.assets()));
        refs.questions(detail.initialConfiguration());
        return refs.response(detail);
    }

    public Result configuration(ProductStorefrontService.Configuration config) {
        var refs = new References();
        refs.questions(config);
        return refs.response(config);
    }

    public Result product(ProductView product) {
        var refs = new References();
        refs.product(product);
        return refs.response(product);
    }

    public Result topics(List<TopicView> topics) {
        var refs = new References();
        topics.forEach(topic -> refs.images(topic.assets()));
        return refs.response(topics);
    }

    private final class References {
        private final Set<String> ids = new LinkedHashSet<>();

        void images(List<AssetView> assets) {
            for (var asset : list(assets)) {
                if (asset != null && asset.image() && asset.id() != null
                        && ("/admin/api/product-master/studio/assets/" + asset.id()).equals(asset.url())) {
                    ids.add(asset.id());
                }
            }
        }

        void groups(List<GroupView> groups) {
            for (var group : list(groups)) {
                images(group.assets());
                for (var value : list(group.values())) images(value.assets());
            }
        }

        void product(ProductView product) {
            if (product == null) return;
            images(product.assets());
            images(product.processAssets());
            groups(product.groups());
            groups(product.orderQuestions());
        }

        void questions(ProductStorefrontService.Configuration config) {
            if (config == null) return;
            for (var step : list(config.steps())) images(step.assets());
            if (config.next() != null) images(config.next().assets());
            for (var card : list(config.products())) images(card.assets());
        }

        Result response(Object data) {
            return new Result(true, null, data, missing(ids));
        }
    }

    private static <T> List<T> list(List<T> values) {
        return values == null ? List.of() : values;
    }

    // No shared cache. Restoring a file is reflected by the next page load.
    Set<String> missing(Collection<String> ids) {
        List<String> ordered = List.copyOf(ids);
        Set<String> missing = new LinkedHashSet<>(ids);
        for (int i=0; i<ordered.size(); i+=200) {
            var batch = ordered.subList(i, Math.min(i+200, ordered.size()));
            try {
                db.query("""
                    SELECT id,disk_name,file_size FROM tb_pm_studio_asset
                    WHERE id IN (:ids) AND owner_type IN ('PRODUCT','PROCESS','GROUP','VALUE','FAQ','INPUT')
                      AND content_type LIKE 'image/%'
                    """, Map.of("ids",batch), rs -> {
                    if (available(rs.getString(2),rs.getLong(3))) missing.remove(rs.getString(1));
                });
            } catch (DataAccessException ex) {
                // Optional preflight failure must not suppress working images or prevent ordering.
                log.warn("V2 image lookup unavailable, retaining original asset links",ex);
                return Set.of();
            }
        }
        if (!missing.isEmpty()) log.debug("V2 unavailable catalog images count={}", missing.size());
        return missing;
    }

    private boolean available(String name, long expectedSize) {
        if (name == null || name.isBlank() || expectedSize <= 0) return false;
        try {
            Path path=base.resolve(name).normalize();
            return base.equals(path.getParent()) && name.equals(path.getFileName().toString())
                    && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    && Files.isReadable(path) && Files.size(path)==expectedSize;
        } catch (InvalidPathException | java.io.IOException | SecurityException e) {
            return false;
        }
    }
}
