export type CallType = 'AUDIO' | 'VIDEO';
export type CallStatus = 'ACTIVE' | 'ENDED';
export type ParticipantStatus = 'JOINED' | 'LEFT';

export interface StartCallRequest {
  groupId: string;
  callType: CallType;
}

export interface CallParticipantResponse {
  id: string;
  callId: string;
  userId: string;
  status: ParticipantStatus;
  joinedAt: string;
  leftAt: string | null;
}

export interface CallSessionResponse {
  id: string;
  groupId: string;
  createdByUserId: string;
  roomName: string;
  callType: CallType;
  status: CallStatus;
  startedAt: string;
  endedAt: string | null;
  endedByUserId: string | null;
  participants: CallParticipantResponse[];
}

export interface CallJoinResponse {
  call: CallSessionResponse;
  livekitToken: string;
  livekitUrl: string;
  tokenExpiresAt: string;
}
