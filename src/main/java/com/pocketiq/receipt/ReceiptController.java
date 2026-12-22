package com.pocketiq.receipt;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import static com.pocketiq.receipt.ReceiptDtos.*;
@RestController
@RequestMapping("/api/receipts")
public class ReceiptController {
 private final ReceiptOcrService service;
 public ReceiptController(ReceiptOcrService service){this.service=service;}
 @PostMapping(value="/scan",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public ScanPreview scan(@RequestPart("file") MultipartFile file){return service.scan(file);}
 @PostMapping("/confirm") public SavedReceipt confirm(@RequestBody ConfirmRequest request){return service.confirm(request);}
 @GetMapping public List<SavedReceipt> list(){return service.list();}
}
