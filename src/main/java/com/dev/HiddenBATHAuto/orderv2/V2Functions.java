package com.dev.HiddenBATHAuto.orderv2;
import org.hibernate.boot.MetadataBuilder;
import org.hibernate.boot.spi.MetadataBuilderContributor;
import org.hibernate.type.StandardBasicTypes;
@SuppressWarnings("removal")
public class V2Functions implements MetadataBuilderContributor {
    public void contribute(MetadataBuilder builder){
        builder.applyFunctions(c->c.getFunctionRegistry().registerPattern("v2address",
            com.dev.HiddenBATHAuto.orderv2.service.order.V2ManagementOrderKeyword.ADDRESS_SQL,
            c.getTypeConfiguration().getBasicTypeRegistry().resolve(StandardBasicTypes.STRING)));
    }
}
