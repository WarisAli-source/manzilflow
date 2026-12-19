package com.manzilflow.ondemand.service;

import java.util.List;
import java.util.Comparator;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ondemand.dto.GoChatDtos.MessageResponse;
import com.manzilflow.ondemand.dto.GoChatDtos.SendMessageRequest;
import com.manzilflow.ondemand.entity.GoChatMessage;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoChatMessageRepository;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoChatService {
    private final GoOrderRepository orders;
    private final GoChatMessageRepository messages;
    private final CustomerRepository customers;
    private final UserRepository users;
    private final GoEventHub events;
    public GoChatService(GoOrderRepository orders, GoChatMessageRepository messages, CustomerRepository customers, UserRepository users, GoEventHub events) {
        this.orders = orders; this.messages = messages; this.customers = customers; this.users = users; this.events = events;
    }
    @Transactional(readOnly = true)
    public List<MessageResponse> customerMessages(Authentication auth, Long id) {
        Customer c = customer(auth);
        GoOrder o = orders.findById(id).filter(x -> x.getCustomer().getId().equals(c.getId())).orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return list(o);
    }
    @Transactional
    public MessageResponse customerSend(Authentication auth, Long id, SendMessageRequest request) {
        Customer c = customer(auth);
        GoOrder o = orders.findByIdForUpdate(id).filter(x -> x.getCustomer().getId().equals(c.getId())).orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return save(o, "CUSTOMER", c.getId(), "Customer", request);
    }
    @Transactional(readOnly = true)
    public List<MessageResponse> driverMessages(Authentication auth, Long id) {
        Driver d = driver(auth);
        GoOrder o = orders.findById(id).filter(x -> x.getDriver() != null && x.getDriver().getId().equals(d.getId())).orElseThrow(() -> new ResourceNotFoundException("Job not found"));
        return list(o);
    }
    @Transactional
    public MessageResponse driverSend(Authentication auth, Long id, SendMessageRequest request) {
        Driver d = driver(auth);
        GoOrder o = orders.findByIdForUpdate(id).filter(x -> x.getDriver() != null && x.getDriver().getId().equals(d.getId())).orElseThrow(() -> new ResourceNotFoundException("Job not found"));
        return save(o, "DRIVER", d.getId(), (d.getFirstName() + " " + d.getLastName()).trim(), request);
    }
    private Customer customer(Authentication a) {
        return customers.findByPhoneNumber(a.getName()).filter(c -> c.isActive() && c.isPhoneVerified()).orElseThrow(() -> new ResourceNotFoundException("Customer account not found"));
    }
    private Driver driver(Authentication a) {
        return users.findByEmailIgnoreCase(a.getName()).map(u -> u.getDriver()).orElseThrow(() -> new ResourceNotFoundException("Driver account not found"));
    }
    private List<MessageResponse> list(GoOrder o) {
        return messages.findTop100ByOrder_IdOrderByCreatedAtDesc(o.getId()).stream()
                .sorted(Comparator.comparing(GoChatMessage::getCreatedAt).thenComparing(GoChatMessage::getId))
                .map(this::response).toList();
    }
    private MessageResponse save(GoOrder o, String type, Long senderId, String name, SendMessageRequest request) {
        if (o.getStatus() == GoStatus.DELIVERED || o.getStatus() == GoStatus.CANCELLED) throw new IllegalArgumentException("Chat is closed for completed or cancelled orders");
        String body = request.message().trim();
        if (body.isEmpty()) throw new IllegalArgumentException("Message cannot be empty");
        GoChatMessage m = new GoChatMessage(); m.setOrder(o); m.setSenderType(type); m.setSenderId(senderId); m.setSenderName(name); m.setMessage(body);
        MessageResponse saved = response(messages.save(m));
        events.changed();
        return saved;
    }
    private MessageResponse response(GoChatMessage m) {
        return new MessageResponse(m.getId(), m.getSenderType(), m.getSenderId(), m.getSenderName(), m.getMessage(), m.getCreatedAt());
    }
}