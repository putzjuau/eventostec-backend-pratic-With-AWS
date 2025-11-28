package com.eventostec.api.service;

import com.amazonaws.services.s3.AmazonS3;
import com.eventostec.api.domain.coupon.Coupon;
import com.eventostec.api.domain.event.*;
import com.eventostec.api.repositories.EventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;


@Service
public class EventService {
    @Autowired
    private AmazonS3 s3Client;

    @Value("${aws.bucket.name}")
    private String bucketName;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private AddressService addressService;

    @Autowired
    private CouponService couponService;

    public Event createEvent(EventRequestDTO data) {
        String imgUrl = " ";

        if (data.imgUrl() != null) {
            imgUrl = this.uploadImg(data.imgUrl());
        }

        Event newEvent = new Event();
        newEvent.setTitle(data.title());
        newEvent.setDescription(data.description());
        newEvent.setEventUrl(data.eventUrl());
        newEvent.setDate(new Date(data.date()));
        newEvent.setImgUrl(imgUrl);
        newEvent.setRemote(data.remote());

        eventRepository.save(newEvent);

        if (Boolean.FALSE.equals(data.remote())) {
            this.addressService.createAddress(data, newEvent);
        }
        return newEvent;
    }

    public List<EventResponseDTO> getUpCommingEvents(int page, int size) {
        //spring ja tem um utilizavel para paginação
        Pageable pageable = PageRequest.of(page, size);
        Page<EventAddressProjection> eventsPage = this.eventRepository.findUpcomingEvents(new Date(), pageable);
        return eventsPage.map(event -> new EventResponseDTO(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getDate(),
                event.getCity() != null ? event.getCity() : "",
                event.getUf() != null ? event.getUf() : "",
                event.getRemote(),
                event.getEventUrl(),
                event.getImgUrl())


        ).stream().toList();
    }

    public List<EventResponseDTO> getFilteredEvents(int page, int size, String city, String uf, Date startDate, Date endDate) {
        city = (city != null) ? city : "";
        uf = (uf != null) ? uf : "";
        startDate = (startDate != null) ? startDate : new Date();
        LocalDateTime future = LocalDateTime.now().plusYears(10);
        endDate = (endDate != null) ? endDate : Date.from(future.atZone(ZoneId.systemDefault()).toInstant());

        Pageable pageable = PageRequest.of(page, size);

        Page<EventAddressProjection> eventsPage = this.eventRepository.findFilteredEvents( city, uf, startDate, endDate, pageable);
        return eventsPage.map(event -> new EventResponseDTO(
                        event.getId(),
                        event.getTitle(),
                        event.getDescription(),
                        event.getDate(),
                        event.getCity() != null ? event.getCity() : "",
                        event.getUf() != null ? event.getUf() : "",
                        event.getRemote(),
                        event.getEventUrl(),
                        event.getImgUrl())
                )
                .stream().toList();
    }

    public List<EventResponseDTO> getSearchEvents(String title) {
        List<EventAddressProjection> events = this.eventRepository.findEventsByTitle(title);
        return events.stream().map(event -> new EventResponseDTO(
                        event.getId(),
                        event.getTitle(),
                        event.getDescription(),
                        event.getDate(),
                        event.getCity() != null ? event.getCity() : "",
                        event.getUf() != null ? event.getUf() : "",
                        event.getRemote(),
                        event.getEventUrl(),
                        event.getImgUrl())
                )
                .toList();
    }

    public EventDetailsDTO getEventDetails(UUID eventId){
        Event event = eventRepository.findById(eventId)
                        .orElseThrow(() -> new IllegalArgumentException("Event not found"));

        List<Coupon> coupons = couponService.consultCoupons(eventId, new Date());

        List<EventDetailsDTO.CouponDTO> couponDTOs = coupons.stream()
                .map(coupon -> new EventDetailsDTO.CouponDTO(
                        coupon.getCode(),
                        coupon.getDiscount(),
                        coupon.getValid())
                )
                .collect(Collectors.toList());


        return new EventDetailsDTO(
                        event.getId(),
                        event.getTitle(),
                        event.getDescription(),
                        event.getDate(),
                        event.getAddress().getCity() != null ? event.getAddress().getCity() : "",
                        event.getAddress().getUf() != null ? event.getAddress().getUf() : "",
                        event.getEventUrl(),
                        event.getImgUrl(),
                        couponDTOs);
    }

    private String uploadImg(MultipartFile multipartFile) {

        String fileName = UUID.randomUUID() + "-" + multipartFile.getOriginalFilename();

        try {
            File file = this.convertMultipartFileToFile(multipartFile);
            s3Client.putObject(bucketName, fileName, file);
            file.delete(); // posso deletar ele pois ele é localmente e ja subiu ao s3
            return s3Client.getUrl(bucketName, fileName).toString(); // to strign para pegarmos a url que acabamos de criar
        } catch (Exception e) {
            System.out.println("Erro ao subir o arquivo");
            return "";
        }
    }

    private File convertMultipartFileToFile(MultipartFile MultipartFile) throws Exception {

        File convFile = new File(Objects.requireNonNull(MultipartFile.getOriginalFilename()));
        FileOutputStream fos = new FileOutputStream(convFile);
        fos.write(MultipartFile.getBytes());
        fos.close();
        return convFile;
    }
}
