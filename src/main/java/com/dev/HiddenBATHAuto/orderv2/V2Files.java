package com.dev.HiddenBATHAuto.orderv2;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class V2Files {
    private V2Files(){}
    public static Path check(String configured, Path candidate){
        Path base=Path.of(configured).toAbsolutePath().normalize();
        Path folder=base.resolve("order-v2");
        Path file=candidate.toAbsolutePath().normalize();
        if(configured.isBlank() || !(file.startsWith(folder.resolve("management")) || file.startsWith(folder.resolve("order")))
                || file.getNameCount()<=folder.getNameCount()+1)
            throw new IllegalArgumentException("V2 발주 파일 경로가 아닙니다.");
        Path step=base;
        for(Path name:base.relativize(file)){
            step=step.resolve(name);
            if(Files.isSymbolicLink(step))throw new IllegalArgumentException("V2 발주 파일 경로에 링크가 있습니다.");
        }
        return file;
    }
    public static void cleanup(String configured,Path candidate,boolean onCommit){
        Path file=check(configured,candidate);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCompletion(int status){
                if(status!=(onCommit ? STATUS_COMMITTED : STATUS_ROLLED_BACK))return;
                try{ Files.deleteIfExists(check(configured,file)); }
                catch(IOException | IllegalArgumentException failure){
                    org.slf4j.LoggerFactory.getLogger(V2Files.class).warn("V2 첨부 정리 실패 {}",file,failure);
                }
            }
        });
    }
}
