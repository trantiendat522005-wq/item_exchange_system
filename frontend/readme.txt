YÊU CẦU BACKEND: MATCH HAI CHIỀU VÀ CHAT THỜI GIAN THỰC

Frontend đã gọi các API sau. API cần xác thực JWT, trừ khi ghi chú khác.

1. SẢN PHẨM
- GET /api/items/mine
  Trả danh sách sản phẩm của tài khoản đang đăng nhập.
- POST /api/items
  Chấp nhận và lưu thêm preferredCategoryId (Integer, tùy chọn) để biết
  danh mục món đồ người đăng muốn nhận. Model Item hiện đã có trường này.

2. MATCH
- GET /api/matching/suggestions?offeredItemId={id}
  Trả các món AVAILABLE của người khác phù hợp nhu cầu hai chiều với món
  offeredItemId. Không cho Match với món của chính mình hoặc món chỉ bán.
- POST /api/matching/requests
  Body: {"offeredItemId": 1, "targetItemId": 2}
  Tạo yêu cầu PENDING; trả {matchId, status, conversationId, message}.
- GET /api/matching/requests
  Trả yêu cầu đến/đi. Mỗi phần tử cần có:
  {matchId, status, initiatedByMe, otherUsername, offeredItem, targetItem,
   conversationId}.
- POST /api/matching/requests/{matchId}/accept
  Chỉ người nhận được xác nhận. Nếu thành công, chuyển MATCHED, tạo
  conversation và trả conversationId.
- POST /api/matching/requests/{matchId}/reject
  Chỉ người nhận được từ chối yêu cầu PENDING.

Quy tắc: cả hai món phải còn AVAILABLE và hỗ trợ EXCHANGE/BOTH; món bán
SELL không được tham gia. Kiểm tra cả hai hướng: nhu cầu của A khớp món B
đưa ra và nhu cầu của B khớp món A đưa ra. Nếu có preferredCategoryId thì
so sánh với categoryId của món đối phương; nếu không có thì đối chiếu từ khóa
exchangePreference với title/description. Không tạo nhiều Match/conversation
cho cùng một cặp món; thao tác accept cần an toàn khi hai request đến đồng thời.

3. CONVERSATION VÀ TIN NHẮN
- GET /api/conversations
  Trả các cuộc trò chuyện của tài khoản:
  {conversationId, otherUsername, offeredItemTitle, targetItemTitle}.
- GET /api/conversations/{conversationId}/messages
  Trả lịch sử tin nhắn, mỗi tin có messageId, conversationId, senderUserId,
  senderUsername, content, createdAt.
- POST /api/conversations/{conversationId}/messages
  REST dự phòng; body {"content":"..."}; lưu và trả tin nhắn đã tạo.
  Giới hạn content: 1-2000 ký tự.

4. WEBSOCKET STOMP
- Endpoint kết nối: /ws. Xác thực JWT từ header Authorization khi CONNECT.
- Client subscribe /user/queue/matches để nhận thông báo yêu cầu Match mới
  hoặc Match thành công. Thông báo cần có matchId, conversationId, peerUsername.
- Client subscribe /user/queue/conversations/{conversationId} để nhận tin nhắn.
- Client gửi tin đến /app/chat/{conversationId}, body {"content":"..."}.
- Chỉ thành viên của conversation được đọc/gửi tin nhắn và subscribe kênh chat.

Cần lưu bền vững Match, Conversation, ChatMessage trong database. Match đầu
tiên cho vào PENDING; khi bên kia chấp nhận (hoặc gửi Match ngược chiều) thì
tạo conversation và thông báo cho cả hai. Endpoint cũ POST /api/matching/search
vẫn là tìm lọc sản phẩm hiện có, không thay thế các API Match phía trên.
