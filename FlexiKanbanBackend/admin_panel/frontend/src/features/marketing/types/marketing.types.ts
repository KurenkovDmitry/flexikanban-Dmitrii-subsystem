export type MarketingBlockType = 'heading' | 'text' | 'image' | 'button' | 'divider' | 'spacer' | 'html';

export interface MarketingBlock {
  id: string;
  type: MarketingBlockType;
  title: string;
  align: 'left' | 'center' | 'right';
  text_color: string;
  background_color: string;
  font_size: number;
  padding_top: number;
  padding_bottom: number;
  text?: string;
  html?: string;
  image_url?: string;
  image_alt?: string;
  image_width?: number;
  button_label?: string;
  button_url?: string;
  button_bg?: string;
  button_text_color?: string;
  divider_color?: string;
  divider_width?: number;
  spacer_height?: number;
}

export interface MarketingBuilderTheme {
  canvas_color: string;
  container_color: string;
  container_width: number;
  font_family: string;
}

export interface MarketingBuilderSchema {
  version: number;
  theme: MarketingBuilderTheme;
  blocks: MarketingBlock[];
}

export interface MarketingTemplate {
  id: string;
  slug: string;
  name: string;
  subject_template: string;
  body_template: string;
  builder_schema?: MarketingBuilderSchema;
  updated_at?: string;
}

export interface MarketingCampaign {
  id?: string;
  subject?: string;
  recipients_count?: number;
  sent_count?: number;
  created_at?: string;
}
